package com.carlosamaral.petlives.shared.domain

/** Perfil do usuário (modelo-dados `app_user.profile`). Um perfil por usuário. */
enum class Profile { ADMIN, VET, OBSERVER, TUTOR }

/** Origem de uma escrita (modelo-dados §2.3). */
enum class SourceDevice { APP_ANDROID, APP_IOS, WEB_PORTAL, TUTOR_PORTAL, SYSTEM }
