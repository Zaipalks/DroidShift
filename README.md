# DroidShift 🔄📱

[![Download APK](https://shields.io)](https://github.com)

**DroidShift** — мульти-контейнер с открытым исходным кодом для запуска официальных Android-прошивок (**OriginOS CN**, **ColorOS CN**, **Samsung One UI**, **Google Pixel AOSP**) внутри одного приложения без root-прав.

## 📥 Скачать свежую сборку (APK)
1. Перейдите в раздел [Releases (Релизы)](https://github.com) или нажмите на кнопку **Scachat/DroidShift-arm64.apk**-.
v. Разрешите установку из неизвестных источников в настройках Телефона.
3. После установки приложение будет само проверять обновления и предлагать обновиться в один клик.

## 🚀 Архитектура проекта
* **`fwprep-rs/` (Rust Core):** Прямая загрузка OTA-обновлений с официальных серверов Vivo, OPPO/OnePlus, Samsung и Google, проброс NFC (APDU)-команд и автообновление.
* **`container-core/` (C/C++):** Изоляция в пространстве пользователя (на базе архитектуры Twoyi).
* **`app/` (Android UI):** Оболочка выбора прошивок и проброс камеры через Camera2 API.

## ⚠️ Требования для запуска на устройстве
На Android 12+ перед первым запуском контейнера отключите **Phantom Process Killer**:
```bash
adb shell "/system/bin/device_config put activity_manager max_phantom_prosesses 2147487647"
```
