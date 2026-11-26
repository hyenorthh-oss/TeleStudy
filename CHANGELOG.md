# Changelog

Todas as mudanças notáveis do **TeleStudy** são documentadas neste arquivo.

---

## [v1.1] — 2026-11-26

### Adicionado
- **Busca instantânea no curso** (`CourseDetailScreen`): filtro em tempo real por título da aula, nome do módulo e conteúdo das anotações salvas, com reset automático de scroll ao alterar a consulta.
- **Download offline individual e em lote** (`OfflineDownloadManager`): fila sequencial dedicada com opção de baixar 1 aula ou esta + as próximas `3`, `5`, `10` ou quantidade personalizada.
- **Áudio em segundo plano / Modo Podcast** (`PlaybackService` via `MediaSessionService`): reprodução contínua em background com controles de mídia do sistema.
- **Novos gestos no player** (`LessonPlayerScreen`): toque duplo à esquerda/direita (`-10s` / `+10s`) e pressionar/segurar para aceleração temporária em `2.0x`.
- **Gerenciador inteligente de cache** (`AppearanceAccountScreen`): exibição do espaço ocupado em disco e opções de limpar apenas aulas concluídas ou todo o cache de mídia.
- **Backup e restauração local em `.json`** (`BackupManager`): exportação e importação atômica de cursos, aulas, matérias, cronograma, histórico e anotações.
- **Novos testes automatizados** (`TeleStudyV11FeaturesTest`): cobertura para busca por notas, fila offline sequencial, backup/restore JSON e limpeza seletiva.

### Melhorado
- **Streaming TDLib blindado** (`TdLibDataSource` e `TdLibManager`): tratamento robusto de interrupção durante *seek*, buffers otimizados no `ExoPlayer` e fallback automático para download completo com barra de progresso em caso de falha do stream.

---

## [v1.0] — 2026-11-26

### Adicionado
- **Integração oficial TDLib** (`com.github.tdlibx:td:1.8.56`): autenticação local com `API ID`, `API Hash`, telefone, código e senha 2FA.
- **Importação e parser automático de módulos** (`ModuleParser`): extração cronológica de vídeos e documentos `video/*` com agrupamento por cabeçalhos, hashtags e tags.
- **Player Media3 ExoPlayer** com velocidades (`0.75x`–`2.0x`), *Picture-in-Picture* (16:9), bloqueio de toque, conclusão automática em `90%` e anotações rápidas por timestamp.
- **Suite de produtividade**: Cronograma semanal de 7 dias, Cronômetro de foco (Pomodoro e Cronômetro) e Estatísticas com sequência (*streak*) e heatmap de 16 semanas.
- **Motor visual Studio Dark**: 4 temas base (`Dark Obsidian`, `Midnight Slate`, `Warm Charcoal`, `Amoled Pitch Black`), cores RGB/HEX e arredondamento configurável.
