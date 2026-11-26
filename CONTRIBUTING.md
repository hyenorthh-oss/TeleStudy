# Contribuindo com o TeleStudy

Obrigado pelo interesse em contribuir com o **TeleStudy**! Pull Requests, relatos de bugs e sugestões de melhorias são muito bem-vindos.

## 🛠️ Preparando o ambiente

1. **Requisitos**:
   - JDK **17**
   - Android SDK **API 34** (`platforms;android-34` e `build-tools;34.0.0`)
2. **Fork & Clone**:
   ```bash
   git clone https://github.com/<seu-usuario>/TeleStudy.git
   cd TeleStudy
   ```
3. **Crie uma branch descritiva**:
   ```bash
   git checkout -b feat/minha-melhoria
   # ou
   git checkout -b fix/correcao-player
   ```

## ✅ Verificações antes de enviar um PR

Sempre execute a suíte de testes unitários/Compose e o build de debug antes de abrir seu Pull Request:

```bash
./gradlew testDebugUnitTest --stacktrace
./gradlew assembleDebug
```

## 📐 Boas práticas do projeto

- Mantenha a arquitetura **MVVM + `StateFlow`** com UI em **Jetpack Compose** usando os tokens de `TeleStudyTheme`.
- Não inclua credenciais pessoais (`API ID`, `API Hash`, keystores, arquivos `.env` ou `local.properties`) nos commits.
- Ao adicionar novas regras de negócio, streaming, backup ou fluxos de UI, inclua testes correspondentes em `app/src/test/java/com/telestudy/app/`.
- Escreva mensagens de commit claras seguindo o padrão convencional (`feat:`, `fix:`, `test:`, `docs:`).

## 🐛 Reportando Problemas

Ao abrir uma issue de bug, informe:
- Versão do app (ex.: `v1.1`) e versão do Android do aparelho
- Passos para reproduzir o problema
- Comportamento esperado vs. observado
