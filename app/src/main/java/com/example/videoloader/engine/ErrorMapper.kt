package com.example.videoloader.engine

object ErrorMapper {
    fun toHumanMessage(rawError: String?): String {
        val err = rawError.orEmpty().lowercase()
        return when {
            "unable to resolve host" in err || "failed to connect" in err ||
                    "timed out" in err || "network is unreachable" in err ->
                "Нет подключения к интернету или сайт не отвечает. Проверьте Wi-Fi или мобильную сеть."

            "private video" in err || "members-only" in err || "login" in err ||
                    "sign in" in err || "cookies" in err || "cannot parse data" in err ||
                    "rate-limit" in err ->
                "Видео закрытое или сайт просит вход в аккаунт (нажмите ⋮ в правом верхнем углу для входа в Facebook/Instagram)."

            "video unavailable" in err || "not available" in err || "has been removed" in err ->
                "Видео удалено или автор запретил его просмотр."

            "/photo/" in err || "unsupported url" in err ->
                "Эта ссылка ведет не на видео (например, на фотоподборку или обычную страницу)."

            "no space left" in err || "enospc" in err ->
                "На телефоне закончилась свободная память. Удалите ненужные фото или видео и попробуйте снова."

            "http error 403" in err || "429" in err ->
                "Сайт временно ограничил загрузку. Попробуйте нажать «Скачать» еще раз через минуту."

            else ->
                "Не удалось скачать ролик. Проверьте, правильно ли скопирована ссылка и открывается ли видео."
        }
    }
}