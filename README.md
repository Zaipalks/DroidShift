# DroidShift 🔄📱

[![Download APK](https://img.shields.io/badge/Скачать_APK-ARM64_Nightly-2ea44f?style=for-the-badge&logo=android)](https://github.com/Zaipalks/DroidShift/releases/latest)

Мульти-контейнер для запуска официальных прошивок **OriginOS CN**, **ColorOS CN**, **One UI** и **Pixel** без root-прав.

## 📥 Скачивание и установка
1. Нажмите кнопку **Скачать APK** выше или откройте раздел [Releases](https://github.com/Zaipalks/DroidShift/releases) и скачайте **DroidShift-arm64.apk**.
2. Разрешите установку из неизвестных источников и установите файл.
3. Новые версии приложение будет находить и предлагать установить само.

## ⚠️ Отключение лимита процессов (Android 12+)
```bash
adb shell "/system/bin/device_config put activity_manager max_phantom_processes 2147487647"
```
