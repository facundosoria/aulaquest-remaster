import type { environment as Produccion } from './environment.production';

// Valores de la imagen que sirve el monolito (configuración `monolith-produccion`). Es una copia entera
// y no un `...production`: así los valores del sistema viejo no llegan al bundle. El tipo obliga a tener
// las mismas claves que producción.
export const environment: typeof Produccion = {
  production: true,
  godMode: false,
  apiUrl: '/api',
  // El monolito no tiene servidor MCP: la dirección del sistema viejo queda afuera.
  agentMcpServerUrl: '',
  // La ayuda por manual la servía llm-service; acá van las guías escritas en el front (`HELP_GUIDES`).
  helpFromManual: false,
  organizationLogoEnabled: true,
  // El ingreso con Google está oculto en modo monolito.
  googleClientId: '',
  customNotificationSoundsEnabled: true,
  gradingPlanEnabled: true,
  chestCoinPrizesEnabled: true,
  chestXpPrizesEnabled: true,
  aiCreditsMockEnabled: false,
  variantsEnabled: false,
  courseJsonImportEnabled: true,
  surveyCommentsEnabled: false,
  notebookKeyChoiceEnabled: true,
  vpcrEnabled: false,
};
