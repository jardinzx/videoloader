package com.example.videoloader.engine

object ErrorMapper {
    fun toHumanMessage(rawError: String?): String {
        val err = rawError.orEmpty().lowercase()
        return when {
            "low_space" in err || "no space left" in err || "enospc" in err ->
                "На телефоне мало свободного места.\nЧто делать: удалите старые ненужные видео или фото и нажмите «Повторить»."

            "audio_convert_failed" in err ->
                "Не удалось сделать MP3 из этого ролика.\nЧто делать: попробуйте ещё раз. Если не выйдет — скачайте как обычное «Видео (MP4)»."

            "unable to resolve host" in err || "failed to connect" in err ||
                    "timed out" in err || "network is unreachable" in err ->
                "Нет интернета или сайт не отвечает.\nЧто делать: проверьте Wi-Fi или мобильный интернет и нажмите «Повторить»."

            "confirm your age" in err || "age-restricted" in err ->
                "Это видео с ограничением по возрасту — без входа в аккаунт сайт его не отдаёт."

            "not available in your country" in err || "geo" in err ->
                "Автор запретил показ этого видео в вашей стране."

            "drm" in err ->
                "Это видео защищено от скачивания — сохранить его нельзя."

            "private video" in err || "members-only" in err || "login required" in err ||
                    "sign in to confirm" in err || "cookies" in err || "rate-limit" in err ->
                "Видео закрытое или сайт просит войти в аккаунт.\nЧто делать: нажмите три точки ⋮ в правом верхнем углу и войдите в Facebook или Instagram."

            "video unavailable" in err || "not available" in err || "has been removed" in err ->
                "Видео удалено или автор закрыл его просмотр."

            "/photo/" in err || "unsupported url" in err ->
                "Эта ссылка ведёт не на видео (например, на фото или обычную страницу).\nЧто делать: скопируйте ссылку именно на само видео или ролик."

            "http error 403" in err || "429" in err ->
                "Сайт временно не даёт скачивать (слишком много попыток).\nЧто делать: подождите 2–3 минуты и нажмите «Повторить»."

            "requested format is not available" in err ->
                "Нужное качество для этого ролика недоступно.\nЧто делать: попробуйте скачать ещё раз позже."

            "ffmpeg" in err || "ffprobe" in err || "postprocessing" in err ->
                "Не удалось собрать файл в память телефона.\nЧто делать: проверьте свободное место и нажмите «Повторить»."

            else ->
                "Не удалось скачать этот ролик.\nЧто делать: проверьте, открывается ли ссылка в браузере, и нажмите «Повторить». Если снова ошибка — нажмите «Скопировать детали ошибки» и отправьте тому, кто помогал настраивать телефон."
        }
    }
}