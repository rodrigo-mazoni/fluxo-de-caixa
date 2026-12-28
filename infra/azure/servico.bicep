// Um serviço HTTP no Container Apps, com sondas na porta de gestão e segredos vindos do Key Vault.
param nome string
param local string
param ambienteId string
param imagem string
param porta int
param portaGestao int
param identidadeId string
@description('Lista de { name, url } com a referência de cada segredo no Key Vault.')
param segredos array
param variaveis array

resource app 'Microsoft.App/containerApps@2024-03-01' = {
  name: nome
  location: local
  identity: { type: 'UserAssigned', userAssignedIdentities: { '${identidadeId}': {} } }
  properties: {
    managedEnvironmentId: ambienteId
    workloadProfileName: 'Consumption'
    configuration: {
      activeRevisionsMode: 'Single'
      ingress: { external: true, targetPort: porta, transport: 'http', allowInsecure: false }
      secrets: [for s in segredos: { name: s.name, keyVaultUrl: s.url, identity: identidadeId }]
    }
    template: {
      containers: [
        {
          name: 'app'
          image: imagem
          resources: { cpu: json('0.5'), memory: '1Gi' }
          env: variaveis
          probes: [
            { type: 'Startup', httpGet: { path: '/actuator/health/liveness', port: portaGestao }, periodSeconds: 5, failureThreshold: 30 }
            { type: 'Liveness', httpGet: { path: '/actuator/health/liveness', port: portaGestao }, periodSeconds: 15 }
            { type: 'Readiness', httpGet: { path: '/actuator/health/readiness', port: portaGestao }, periodSeconds: 5 }
          ]
        }
      ]
      scale: {
        minReplicas: 2 // o publicador da outbox e o consumidor precisam estar sempre ativos
        maxReplicas: 6
        rules: [
          { name: 'http', http: { metadata: { concurrentRequests: '40' } } }
          { name: 'cpu', custom: { type: 'cpu', metadata: { type: 'Utilization', value: '70' } } }
        ]
      }
    }
  }
}

output url string = 'https://${app.properties.configuration.ingress.fqdn}'
