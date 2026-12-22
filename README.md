# DroidShift 🔄📱

**DroidShift** — мульти-контейнер с открытым исходным кодом для запуска официальных Android-прошивок (**OriginOS CN**, **ColorOS CN**, **Samsung One UI**, **Google Pixel AOSP**) внутри одного приложения без root-прав.

## 🚀 Архитектура проекта
* **`fwprep-rs/` (Rust Core):** Прямая загрузка OTA-обновлений с официальных серверов Vivo, OPPO/OnePlus, Samsung и Google, потоковая распаковка образов (`payload.bin` / `super.img`) и автоматический патчинг системных скриптов от привязок к чужому железу.
* **`container-core/` (C/C++):** Изоляция в пространстве пользователя (на базе архитектуры Twoyi), программная эмуляция `Binder` и HAL-заглушки.
* **`app/` (Android UI):** Оболочка выбора прошивок, мастер настройки и проброс камеры через `Camera2 API`.

## 📋 Поддерживаемые профили
- [x] **Google Pixel (AOSP Base)** — базовая отладочная среда
- [ ] **Vivo X300 Ultra (OriginOS CN)** — в разработке
- [ ] **OPPO / OnePlus (ColorOS CN)** — в разработке
- [ ] **Samsung Galaxy (One UI)** — в разработке

## ⚠️ Требования для запуска на устройстве
На Android 12+ перед первым запуском контейнера необходимо отключить **Phantom Process Killer** (ограничение в 32 дочерних процесса) через *Настройки → Для разработчиков → Ограничение дочерних процессов* или через ADB:
```bash
adb shell "/system/bin/device_config put activity_manager max_phantom_processes 2147483647"
```
