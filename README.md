<div align="center">

<a href="https://github.com/hyenorthh-oss/TeleStudy">
  <img src="docs/assets/hero-banner.svg" alt="TeleStudy Banner" width="100%" />
</a>

<h1>TeleStudy</h1>

<p>
  <strong>Transforme canais e grupos de estudo do Telegram em uma plataforma nativa fluida (60fps+) e offline-first no Android.</strong>
</p>

<p>
  <a href="https://developer.android.com">
    <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026%E2%80%9334)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0+" />
  </a>
  <a href="https://kotlinlang.org">
    <img src="https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" />
  </a>
  <a href="https://developer.android.com/compose">
    <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  </a>
  <a href="https://developer.android.com/media/media3">
    <img src="https://img.shields.io/badge/Media3-ExoPlayer%201.4.1-01875F?style=flat-square&logo=googleplay&logoColor=white" alt="Media3 ExoPlayer" />
  </a>
  <a href="https://core.telegram.org/tdlib">
    <img src="https://img.shields.io/badge/TDLib-1.8.56-26A5E4?style=flat-square&logo=telegram&logoColor=white" alt="TDLib" />
  </a>
  <a href="../../releases/latest">
    <img src="https://img.shields.io/github/v/release/hyenorthh-oss/TeleStudy?color=10B981&label=Release&style=flat-square" alt="Release v1.1" />
  </a>
  <a href="https://github.com/hyenorthh-oss/TeleStudy/actions/workflows/build.yml">
    <img src="https://github.com/hyenorthh-oss/TeleStudy/actions/workflows/build.yml/badge.svg" alt="Build TeleStudy APK" />
  </a>
</p>

<p>
  <a href="../../releases/latest">Baixar APK (v1.1)</a>
  &nbsp;•&nbsp;
  <a href="#-funcionalidades">Funcionalidades</a>
  &nbsp;•&nbsp;
  <a href="#-arquitetura--stack">Arquitetura</a>
  &nbsp;•&nbsp;
  <a href="#-como-configurar">Como Configurar</a>
  &nbsp;•&nbsp;
  <a href="README.en.md">🇺🇸 English</a>
</p>

</div>

---

## 📖 Sobre o Projeto

Estudar por canais e grupos no Telegram costuma ser improdutivo: você perde o ponto exato onde parou uma aula, rola mensagens infinitas para encontrar o próximo módulo, não tem controle fino de velocidade ou anotações por tempo e fica refém da conexão a todo momento.

O **TeleStudy** resolve esse problema oferecendo uma experiência nativa de **estúdio de aprendizado para Android**, conectando-se diretamente à sua conta via **TDLib oficial** (localmente no dispositivo, sem servidores intermediários). Ele converte canais, grupos e supergrupos de vídeo em cursos estruturados, com streaming progressivo fluido, downloads offline sob demanda, cronograma semanal, cronômetro Pomodoro e métricas reais de consistência.

<div align="center">
  <img src="docs/assets/screens-showcase.svg" alt="Preview das telas do TeleStudy" width="100%" />
</div>

---

## ⚡ Funcionalidades

### 🎬 Streaming Progressivo Real (`TdLibDataSource` + Media3)
- Motor customizado **`TdLibDataSource`** integrado ao **Media3 ExoPlayer** para leitura progressiva por *offset* diretamente da TDLib, permitindo *seek* rápido sem aguardar o download integral do arquivo.
- **Fallback automático inteligente**: caso o stream encontre interrupção ou erro de leitura, o player prepara o arquivo completo localmente com barra de progresso em tempo real.

### 📚 Organização de Cursos & Metas
- **Módulos ou Lista Linear**: o `ModuleParser` analisa o histórico do chat em ordem cronológica e agrupa vídeos (e documentos `video/*`) por cabeçalhos, hashtags (`#módulo1`, `#semana2`) ou tags (`[Módulo]`). Você também pode criar módulos, renomear e mover aulas manualmente.
- **Personalização local e métricas do curso**: edite título e capa do curso localmente, defina **metas diárias de estudo em minutos** e acompanhe o percentual concluído, tempo assistido e **horas restantes** diretamente nos cards.

### 🔍 Busca Instantânea & Downloads Offline em Lote
- **Busca em tempo real**: filtre cursos extensos instantaneamente por título da aula, nome do módulo ou texto salvo nas suas anotações.
- **Fila sequencial de download offline**: pressione e segure qualquer aula para baixar apenas ela ou enfileirar essa + as próximas **3, 5, 10 ou N aulas** via `OfflineDownloadManager`, com progresso por aula e opção de cancelar/remover.

### 🎧 Player Avançado, Gestos & Anotações
- **Gestos no player**: toque duplo nas laterais para retroceder/avançar **10 segundos** (`-10s` / `+10s`), pressionar e segurar para aceleração temporária em **2.0x** (soltou, volta à velocidade normal) e **bloqueio de toque** contra toques acidentais.
- **Velocidades de reprodução**: seleção rápida entre `0.75x`, `1.0x`, `1.25x`, `1.5x`, `1.75x` e `2.0x`.
- **Picture-in-Picture (PiP)** em 16:9 (botão dedicado e entrada automática ao sair do app durante a reprodução) e **Modo Áudio / Segundo Plano** via `PlaybackService` (`MediaSessionService`).
- **Conclusão em 90% & Anotações com Timestamp**: aulas são marcadas como concluídas automaticamente ao atingir 90% (ou manualmente) e suas **Anotações Rápidas** ficam vinculadas ao milissegundo exato — toque na nota para saltar direto para o ponto do vídeo.

### 🗓️ Cronograma, Cronômetro & Estatísticas
- **Cronograma semanal compacto**: visualize todos os **7 dias lado a lado** (`Seg` a `Dom`), cadastre matérias coloridas com sigla e vínculo opcional a cursos e inicie sessões de foco com um toque.
- **Cronômetro Livre & Pomodoro**: relógio circular animado com presets de **15m, 25m, 45m e 60m** ou modo **Cronômetro** contínuo, registrando o tempo estudado no log diário e na meta do curso.
- **Estatísticas com Heatmap**: acompanhe **Sequência Atual**, **Recorde**, **Total de Horas**, **Aulas Concluídas** e um **heatmap interativo de 16 semanas**.

### 💾 Cache Inteligente & Backup Local em `.json`
- **Limpeza seletiva de armazenamento**: visualize o espaço total ocupado pelos vídeos e escolha entre **limpar apenas aulas já concluídas** (preservando todo o progresso e notas) ou **limpar todo o cache de mídia**.
- **Backup e restauração atômica (`BackupManager`)**: exporte e restaure cursos, aulas, matérias, cronograma, histórico e anotações em um único arquivo `.json`.

### 🎨 Temas Escuros Calibrados (Studio Dark)
- **4 temas base**: *Dark Obsidian* (`#09090B`), *Midnight Slate* (`#0B101B`), *Warm Charcoal* (`#12100E`) e *AMOLED Pitch Black* (`#000000`).
- **Customização fina**: 5 presets de destaque (*Emerald Focus*, *Electric Cyan*, *Amber Study*, *Crimson Red*, *Violet Edge*), sliders **RGB**, campo **HEX personalizado** e ajuste de arredondamento dos cards (`6dp` a `24dp`).

---

## 🏗️ Arquitetura & Stack

<div align="center">
  <img src="docs/assets/architecture.svg" alt="Arquitetura técnica do TeleStudy" width="100%" />
</div>

| Pilar / Camada | Implementação no TeleStudy |
| :--- | :--- |
| **Linguagem & Concorrência** | **Kotlin** (`2.0.21`), Coroutines, `Flow` / `StateFlow` e `kotlinx-collections-immutable` |
| **Interface (UI)** | **Jetpack Compose** (`BOM 2024.10.01`) com **Material 3**, Navigation Compose e Coil |
| **Arquitetura** | **MVVM / Clean Architecture** por camadas (`data/local`, `data/telegram`, `data/media`, `data/repository`, `ui/viewmodel`, `ui/screens`) |
| **Persistência Local** | **Room Database** (`2.6.1` com **KSP**) para cursos, aulas, módulos, agenda, logs e notas + **Jetpack DataStore** para preferências e credenciais |
| **Mídia & Background** | **Media3 ExoPlayer** (`1.4.1`), `PlaybackService` (`MediaSessionService`) e `TdLibDataSource` customizado |
| **Cliente Telegram** | **TDLib** (`com.github.tdlibx:td:1.8.56`) com fila de thumbnails e `OfflineDownloadManager` |
| **Qualidade & CI/CD** | Testes automatizados (JUnit 4, Robolectric `4.13`, Compose UI Test) executados via **GitHub Actions** ([`.github/workflows/build.yml`](.github/workflows/build.yml)) com geração automática de APK e Release |

---

## 🚀 Como Configurar

### 1. Instalar o aplicativo
1. Acesse a página de [**Releases**](../../releases/latest) e baixe o arquivo **`TeleStudy-v1.1.apk`**.
2. Instale no seu dispositivo **Android 8.0 (API 26) ou superior** (`arm64-v8a` / `armeabi-v7a`).

### 2. Obter `API_ID` e `API_HASH` no Telegram
Por usar a **TDLib** diretamente no aparelho, você precisa das suas chaves pessoais de desenvolvedor do Telegram:
1. Acesse [**my.telegram.org**](https://my.telegram.org) e faça login com seu número de telefone.
2. Clique em **API development tools** e preencha o formulário simples para criar um aplicativo.
3. Copie o **`App api_id`** (`API ID`) e o **`App api_hash`** (`API Hash`).
4. Abra o **TeleStudy**, informe `API ID` e `API Hash` na tela inicial (ou em *Aparência & Conta*) e autentique com seu telefone, código de verificação e senha 2FA (caso utilize).

### 3. Importar seus canais de estudo
1. Na aba **Cursos**, toque em **Escolher Curso**.
2. Pesquise e selecione qualquer canal, grupo ou supergrupo da sua conta.
3. O **TeleStudy** fará a leitura do histórico, identificará vídeos e organizará automaticamente os módulos para você começar a estudar.

<details>
<summary><strong>🛠️ Compilar a partir do código-fonte (Opcional)</strong></summary>

Requisitos: **JDK 17** e **Android SDK API 34** (`build-tools;34.0.0`).

```bash
git clone https://github.com/hyenorthh-oss/TeleStudy.git
cd TeleStudy

# Rodar todos os testes unitários e de UI (Robolectric + Compose Test)
./gradlew testDebugUnitTest --stacktrace

# Gerar o APK de debug
./gradlew assembleDebug
```

</details>

---

## ⚖️ Aviso Legal

- O **TeleStudy** é um cliente **independente e não oficial**, desenvolvido sobre a biblioteca oficial **TDLib (Telegram Database Library)** e sem qualquer vínculo ou afiliação com o Telegram FZ-LLC.
- Toda comunicação ocorre diretamente entre o seu dispositivo e os servidores do Telegram usando suas próprias credenciais (`API_ID` e `API_HASH`), armazenadas exclusivamente no aparelho.
- O aplicativo não hospeda, indexa, distribui nem fornece cursos ou arquivos de mídia; **o usuário é integralmente responsável pelo conteúdo acessado, baixado ou organizado através da sua própria conta do Telegram**.

---

## 📄 Documentação Adicional

- 📋 [**Changelog**](CHANGELOG.md) · 🤝 [**Guia de Contribuição**](CONTRIBUTING.md) · 🔒 [**Política de Segurança**](SECURITY.md)
