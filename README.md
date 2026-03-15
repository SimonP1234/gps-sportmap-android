# GMapApp25f

GMapApp25f is an Android GPS tracking app built with Kotlin and Jetpack Compose. It is designed for recording outdoor movement sessions directly on a map while keeping the interface simple and practical for everyday use.

The app allows users to start and stop tracking sessions, collect GPS points in real time, and mark important locations as checkpoints or waypoints. Recorded sessions can be reviewed later in the history view, resumed when needed, renamed, and exported as GPX files for sharing or use in other mapping tools.

GMapApp25f supports both offline and online usage. In offline mode, session data is stored locally on the device. When signed in, the app can sync session data with the backend service so progress is not limited to local storage only.

Main technologies used in this project include:
- Kotlin
- Jetpack Compose
- Google Maps SDK / Maps Compose
- Android location services
- Room database for local persistence
