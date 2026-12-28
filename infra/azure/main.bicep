// Ambiente de produção do Fluxo de Caixa (docs/3-arquitetura-alvo.md).
// Bancos e mensageria ficam sem endereço público. O gateway (API Management) não faz parte deste arquivo.
targetScope = 'resourceGroup'

@description('Prefixo dos recursos.')
@minLength(3)
@maxLength(10)
param prefixo string = 'fluxocx'
param local string = resourceGroup().location
@description('Imagem do serviço de lançamentos, com tag imutável.')
param imagemLancamentos string
@description('Imagem do serviço de consolidado, com tag imutável.')
param imagemConsolidado string
@description('Emissor dos tokens (OpenID Connect).')
param jwtEmissor string
@description('Endereço das chaves públicas do emissor.')
param jwtChaves string
@secure()
param senhaBancoLancamentos string
@secure()
param senhaBancoConsolidado string
@description('Réplica do banco de lançamentos em outra zona.')
param altaDisponibilidade bool = true

var sufixo = uniqueString(resourceGroup().id)
var topico = 'lancamentos.registrados.v1'
var dlq = '${topico}.dlq'
var papelLeitorDeSegredos = '4633458b-17de-408a-b874-0445c86b69e6' // Key Vault Secrets User

// ---------- Rede
resource rede 'Microsoft.Network/virtualNetworks@2024-05-01' = {
  name: '${prefixo}-vnet'
  location: local
  properties: {
    addressSpace: { addressPrefixes: ['10.20.0.0/16'] }
    subnets: [
      {
        name: 'aplicacoes'
        properties: {
          addressPrefix: '10.20.0.0/24'
          delegations: [{ name: 'aca', properties: { serviceName: 'Microsoft.App/environments' } }]
        }
      }
      {
        name: 'bancos'
        properties: {
          addressPrefix: '10.20.1.0/24'
          delegations: [{ name: 'pg', properties: { serviceName: 'Microsoft.DBforPostgreSQL/flexibleServers' } }]
        }
      }
      { name: 'privados', properties: { addressPrefix: '10.20.2.0/24' } }
    ]
  }
  resource aplicacoes 'subnets' existing = { name: 'aplicacoes' }
  resource bancos 'subnets' existing = { name: 'bancos' }
  resource privados 'subnets' existing = { name: 'privados' }
}

resource dnsBancos 'Microsoft.Network/privateDnsZones@2020-06-01' = {
  name: '${prefixo}.private.postgres.database.azure.com'
  location: 'global'
  resource vinculo 'virtualNetworkLinks' = {
    name: 'vnet'
    location: 'global'
    properties: { virtualNetwork: { id: rede.id }, registrationEnabled: false }
  }
}

resource dnsEventos 'Microsoft.Network/privateDnsZones@2020-06-01' = {
  name: 'privatelink.servicebus.windows.net'
  location: 'global'
  resource vinculo 'virtualNetworkLinks' = {
    name: 'vnet'
    location: 'global'
    properties: { virtualNetwork: { id: rede.id }, registrationEnabled: false }
  }
}

// ---------- Observabilidade
resource logs 'Microsoft.OperationalInsights/workspaces@2023-09-01' = {
  name: '${prefixo}-logs'
  location: local
  properties: { sku: { name: 'PerGB2018' }, retentionInDays: 30 }
}

// ---------- Bancos: o que guarda a verdade tem alta disponibilidade; o que pode ser refeito, não
resource bancoLancamentos 'Microsoft.DBforPostgreSQL/flexibleServers@2024-08-01' = {
  name: '${prefixo}-lancamentos-${sufixo}'
  location: local
  sku: { name: 'Standard_D2ds_v5', tier: 'GeneralPurpose' }
  properties: {
    version: '17'
    administratorLogin: 'lancamentos'
    administratorLoginPassword: senhaBancoLancamentos
    storage: { storageSizeGB: 64, autoGrow: 'Enabled' }
    backup: { backupRetentionDays: 35, geoRedundantBackup: 'Disabled' }
    highAvailability: { mode: altaDisponibilidade ? 'ZoneRedundant' : 'Disabled' }
    network: { delegatedSubnetResourceId: rede::bancos.id, privateDnsZoneArmResourceId: dnsBancos.id }
  }
  dependsOn: [dnsBancos::vinculo]
  resource base 'databases' = { name: 'lancamentos' }
}

resource bancoConsolidado 'Microsoft.DBforPostgreSQL/flexibleServers@2024-08-01' = {
  name: '${prefixo}-consolidado-${sufixo}'
  location: local
  sku: { name: 'Standard_B2s', tier: 'Burstable' }
  properties: {
    version: '17'
    administratorLogin: 'consolidado'
    administratorLoginPassword: senhaBancoConsolidado
    storage: { storageSizeGB: 32, autoGrow: 'Enabled' }
    backup: { backupRetentionDays: 7, geoRedundantBackup: 'Disabled' }
    highAvailability: { mode: 'Disabled' }
    network: { delegatedSubnetResourceId: rede::bancos.id, privateDnsZoneArmResourceId: dnsBancos.id }
  }
  dependsOn: [dnsBancos::vinculo]
  resource base 'databases' = { name: 'consolidado' }
}

// ---------- Mensageria: cada serviço só pode o que precisa
resource eventos 'Microsoft.EventHub/namespaces@2024-01-01' = {
  name: '${prefixo}-eventos-${sufixo}'
  location: local
  sku: { name: 'Standard', tier: 'Standard', capacity: 1 }
  properties: {
    kafkaEnabled: true
    isAutoInflateEnabled: true
    maximumThroughputUnits: 2
    minimumTlsVersion: '1.2'
    publicNetworkAccess: 'Disabled'
  }
  resource registrados 'eventhubs' = {
    name: topico
    properties: { partitionCount: 6, messageRetentionInDays: 7 }
    resource publicar 'authorizationRules' = { name: 'lancamentos-publica', properties: { rights: ['Send'] } }
    resource consumir 'authorizationRules' = { name: 'consolidado-consome', properties: { rights: ['Listen'] } }
  }
  resource descartados 'eventhubs' = {
    name: dlq
    properties: { partitionCount: 1, messageRetentionInDays: 7 }
    resource publicar 'authorizationRules' = { name: 'consolidado-descarta', properties: { rights: ['Send'] } }
  }
}

resource acessoEventos 'Microsoft.Network/privateEndpoints@2024-05-01' = {
  name: '${prefixo}-eventos'
  location: local
  properties: {
    subnet: { id: rede::privados.id }
    privateLinkServiceConnections: [
      { name: 'eventos', properties: { privateLinkServiceId: eventos.id, groupIds: ['namespace'] } }
    ]
  }
  resource dns 'privateDnsZoneGroups' = {
    name: 'padrao'
    properties: { privateDnsZoneConfigs: [{ name: 'eventos', properties: { privateDnsZoneId: dnsEventos.id } }] }
  }
}

// ---------- Segredos: um cofre por serviço, lido só pela identidade daquele serviço
resource identidades 'Microsoft.ManagedIdentity/userAssignedIdentities@2023-01-31' = [for s in ['lancamentos', 'consolidado']: {
  name: '${prefixo}-${s}'
  location: local
}]

resource cofres 'Microsoft.KeyVault/vaults@2023-07-01' = [for s in ['lanc', 'cons']: {
  name: take('${prefixo}-${s}-${sufixo}', 24)
  location: local
  properties: {
    tenantId: tenant().tenantId
    sku: { family: 'A', name: 'standard' }
    enableRbacAuthorization: true
    enablePurgeProtection: true
  }
}]

resource permissoes 'Microsoft.Authorization/roleAssignments@2022-04-01' = [for i in range(0, 2): {
  name: guid(cofres[i].id, identidades[i].id, papelLeitorDeSegredos)
  scope: cofres[i]
  properties: {
    principalId: identidades[i].properties.principalId
    principalType: 'ServicePrincipal'
    roleDefinitionId: subscriptionResourceId('Microsoft.Authorization/roleDefinitions', papelLeitorDeSegredos)
  }
}]

var jaasInicio = 'org.apache.kafka.common.security.plain.PlainLoginModule required username="$ConnectionString" password="'

resource senhaLancamentos 'Microsoft.KeyVault/vaults/secrets@2023-07-01' = {
  parent: cofres[0]
  name: 'banco-senha'
  properties: { value: senhaBancoLancamentos }
}
resource jaasLancamentos 'Microsoft.KeyVault/vaults/secrets@2023-07-01' = {
  parent: cofres[0]
  name: 'kafka-produtor'
  properties: { value: '${jaasInicio}${eventos::registrados::publicar.listKeys().primaryConnectionString}";' }
}
resource senhaConsolidado 'Microsoft.KeyVault/vaults/secrets@2023-07-01' = {
  parent: cofres[1]
  name: 'banco-senha'
  properties: { value: senhaBancoConsolidado }
}
resource jaasConsumidor 'Microsoft.KeyVault/vaults/secrets@2023-07-01' = {
  parent: cofres[1]
  name: 'kafka-consumidor'
  properties: { value: '${jaasInicio}${eventos::registrados::consumir.listKeys().primaryConnectionString}";' }
}
resource jaasDlq 'Microsoft.KeyVault/vaults/secrets@2023-07-01' = {
  parent: cofres[1]
  name: 'kafka-produtor'
  properties: { value: '${jaasInicio}${eventos::descartados::publicar.listKeys().primaryConnectionString}";' }
}

// ---------- Aplicações
resource ambiente 'Microsoft.App/managedEnvironments@2024-03-01' = {
  name: '${prefixo}-apps'
  location: local
  properties: {
    vnetConfiguration: { infrastructureSubnetId: rede::aplicacoes.id }
    workloadProfiles: [{ name: 'Consumption', workloadProfileType: 'Consumption' }]
    zoneRedundant: true
    appLogsConfiguration: {
      destination: 'log-analytics'
      logAnalyticsConfiguration: { customerId: logs.properties.customerId, sharedKey: logs.listKeys().primarySharedKey }
    }
  }
}

var ambienteComum = [
  { name: 'KAFKA_SERVIDORES', value: '${eventos.name}.servicebus.windows.net:9093' }
  { name: 'SPRING_KAFKA_SECURITY_PROTOCOL', value: 'SASL_SSL' }
  { name: 'SPRING_KAFKA_PROPERTIES_SASL_MECHANISM', value: 'PLAIN' }
  // Os tópicos nascem neste arquivo; as aplicações não têm permissão para criá-los.
  { name: 'SPRING_KAFKA_ADMIN_AUTO_CREATE', value: 'false' }
  { name: 'JWT_EMISSOR', value: jwtEmissor }
  { name: 'JWT_CHAVES', value: jwtChaves }
  { name: 'DB_SENHA', secretRef: 'banco-senha' }
  { name: 'SPRING_KAFKA_PRODUCER_PROPERTIES_SASL_JAAS_CONFIG', secretRef: 'kafka-produtor' }
]

module lancamentos 'servico.bicep' = {
  name: 'lancamentos'
  params: {
    nome: '${prefixo}-lancamentos'
    local: local
    ambienteId: ambiente.id
    imagem: imagemLancamentos
    porta: 8081
    portaGestao: 9081
    identidadeId: identidades[0].id
    segredos: [
      { name: 'banco-senha', url: senhaLancamentos.properties.secretUri }
      { name: 'kafka-produtor', url: jaasLancamentos.properties.secretUri }
    ]
    variaveis: concat(ambienteComum, [
      { name: 'DB_URL', value: 'jdbc:postgresql://${bancoLancamentos.properties.fullyQualifiedDomainName}:5432/lancamentos?sslmode=require' }
    ])
  }
  dependsOn: [permissoes, acessoEventos::dns, bancoLancamentos::base]
}

module consolidado 'servico.bicep' = {
  name: 'consolidado'
  params: {
    nome: '${prefixo}-consolidado'
    local: local
    ambienteId: ambiente.id
    imagem: imagemConsolidado
    porta: 8082
    portaGestao: 9082
    identidadeId: identidades[1].id
    segredos: [
      { name: 'banco-senha', url: senhaConsolidado.properties.secretUri }
      { name: 'kafka-produtor', url: jaasDlq.properties.secretUri }
      { name: 'kafka-consumidor', url: jaasConsumidor.properties.secretUri }
    ]
    variaveis: concat(ambienteComum, [
      { name: 'DB_URL', value: 'jdbc:postgresql://${bancoConsolidado.properties.fullyQualifiedDomainName}:5432/consolidado?sslmode=require' }
      { name: 'SPRING_KAFKA_CONSUMER_PROPERTIES_SASL_JAAS_CONFIG', secretRef: 'kafka-consumidor' }
    ])
  }
  dependsOn: [permissoes, acessoEventos::dns, bancoConsolidado::base]
}

output urlLancamentos string = lancamentos.outputs.url
output urlConsolidado string = consolidado.outputs.url
