# Política de Segurança e Privacidade

## 🔒 Tratamento de Credenciais e Dados no TeleStudy

O **TeleStudy** foi projetado com abordagem *local-first*:

- **Credenciais da API do Telegram (`API ID` e `API Hash`)**: são inseridas pelo próprio usuário e armazenadas exclusivamente no dispositivo via Jetpack `DataStore` (`telestudy_prefs`).
- **Sessão TDLib e mídia em cache**: o banco local da TDLib e os vídeos baixados permanecem no armazenamento privado do aplicativo no dispositivo.
- **Dados de estudo e backups**: cursos, módulos, progresso das aulas, notas, cronograma e logs de estudo são persistidos localmente em SQLite (Room) e só saem do dispositivo se você exportar manualmente um arquivo `.json` pelo seletor do sistema.
- **Sem telemetria ou backend próprio**: o aplicativo comunica-se apenas diretamente com os servidores do Telegram através da biblioteca oficial **TDLib**.

## 📣 Reportando Vulnerabilidades

Se você identificar alguma falha de segurança no código-fonte ou no tratamento de arquivos/credenciais:

1. **Não publique** detalhes exploráveis em issues públicas imediatamente.
2. Entre em contato diretamente com o mantenedor pelo GitHub ([`hyenorthh-oss`](https://github.com/hyenorthh-oss)) descrevendo o vetor encontrado, impacto e passos de reprodução.
3. Assim que confirmada, a correção será priorizada e publicada em uma nova release.
