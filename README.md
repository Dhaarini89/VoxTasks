# VoxTasks
# VoxTask 🎙️

**Your voice. Your tasks. Your day, simplified.**

VoxTask is an Android application designed to make everyday task and grocery management easier through natural voice commands.

Instead of manually typing and organising lists, users can simply speak. AI processes the spoken input, understands the intent, and converts it into structured tasks or grocery items.

## ✨ Features

### 📝 To-Do Management
- Create tasks using natural voice commands.
- Automatically extract task details from spoken sentences.
- Support natural-language due dates such as today, tomorrow, and specific future dates.
- Mark tasks as completed.
- Delete tasks using voice commands.
- View and manage tasks in an organised interface.

### 🛒 Grocery Management
- Add multiple grocery items through a single voice command.
- Extract individual grocery items from natural speech.
- Maintain a separate grocery list.
- Mark grocery items as completed.
- Save grocery lists for reuse.

### 🎤 Voice-First Experience
- Android SpeechRecognizer for speech recognition.
- Natural-language processing through a cloud-based AI service.
- Structured JSON responses for predictable application behaviour.
- Simple interface designed around voice interaction.

## 🏗️ Technology Stack

| Component | Technology |
|---|---|
| Platform | Android |
| Language | Kotlin |
| UI Framework | Jetpack Compose |
| Speech Recognition | Android SpeechRecognizer |
| Local Database | Room |
| Asynchronous Operations | Kotlin Coroutines |
| Backend API | Cloudflare Workers |
| AI Integration | OpenRouter |
| Communication | HTTPS / JSON |

## 🧠 Architecture

VoxTask uses a lightweight cloud AI architecture.

```text
             Android Application
                     |
                     |
             Voice Input
                     |
                     v
          Android SpeechRecognizer
                     |
                     v
              Recognised Text
                     |
                     v
             Cloudflare Worker
                     |
              API Validation
                     |
                     v
                OpenRouter
                     |
                     v
              AI Processing
                     |
                     v
             Structured JSON
                     |
                     v
              Android App
                     |
                     v
               Room Database
                     |
                     v
              Display Tasks
```

### Why this architecture?

- **No dedicated AI server:** AI processing is delegated to a cloud provider.
- **Secure API integration:** AI credentials are kept on the backend rather than embedded in the Android application.
- **Lightweight backend:** Cloudflare Workers handles API requests and validation.
- **Local-first storage:** Tasks and grocery items are stored locally using Room.
- **Cost-conscious:** OpenRouter provides access to different AI models, allowing flexibility in model selection and cost.

## 🔐 Backend Configuration

The Cloudflare Worker provides the AI integration endpoint.

Base URL:

`https://voxtask-api.gdhaarini.workers.dev/`

Endpoints:

| Endpoint | Method | Purpose |
|---|---|---|
| `/health` | GET | Check API availability |
| `/api/ai` | POST | Process natural-language input |

Backend secrets:

- `OPENROUTER_API_KEY`
- `VOXTASK_DEV_TOKEN` (development authentication)

Sensitive credentials should never be committed to the repository or embedded in the Android APK.

## 🚀 Getting Started

### Prerequisites

- Android Studio
- JDK compatible with the Android Gradle Plugin
- Android SDK
- Kotlin
- An Android device or emulator

### Installation

1. Clone the repository:

```bash
git clone https://github.com/Dhaarini89/VoxTasks.git
```

2. Open the project in Android Studio.

3. Allow Gradle to sync and download the required dependencies.

4. Configure the backend endpoint and authentication settings as required by your development environment.

5. Run the application on an Android device or emulator.

## 🔮 Future Enhancements

- Cloud synchronisation across multiple devices.
- Improved conversational task management.
- More flexible natural-language date and reminder handling.
- Smart categorisation and organisation of tasks.
- Production-ready authentication and API protection.
- Enhanced AI model selection and optimisation.

## 🎯 Project Vision

VoxTask aims to reduce the effort involved in managing everyday responsibilities.

The goal is simple:

**Think it. Say it. Get it done.**

