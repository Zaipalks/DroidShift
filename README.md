# DroidShift

**Multi-ROM Android Container • Установка и запуск любых Android-прошивок без root-прав**

[![Download DroidShift APK](https://shields.io)](https://github.com/Zaipalks/DroidShift/releases/download/latest-nightly/DroidShift-arm64.apk)

👉 **[Скачать актуальный DroidShift-arm64.apk (прямая ссылка)](https://github.com/Zaipalks/DroidShift/releases/download/latest-nightly/DroidShift-arm64.apk)**

---

### О нас
**DroidShift** — независимый open-source проект, созданный для энтузиастов мобильных операционных систем. Наша цель — дать пользователям возможность запускать **любую Android-прошивку** (OriginOS, ColorOS, OneUI, HyperOS, Pixel UI, LineageOS, AOSP и любые кастомные сборки) на одном смартфоне в изолированном контейнере без разблокировки загрузчика и без root-прав.

---

### Основные возможности
* **Установка любой Android ОС:** Достаточно выбрать стандартный OTA `.zip` архив с `payload.bin` внутри — DroidShift сам извлечёт системные разделы и подготовит слот к запуску.
* **Поддержка современных форматов прошивок:** Встроенный движок на Rust и нативные утилиты распаковывают `payload.bin` (XZ, Zstd, Bzip2), образы файловых систем **EROFS** (включая сжатие LZ4) и **Ext4**, а также системные модули **.apex / .capex**.
* **Multi-ROM без root-прав:** Каждая прошивка живёт в своём изолированном контейнере с собственной файловой системой, ART VM и аппаратным выводом изображения через `ANativeWindow`.

---

### Как запустить свою прошивку
1. Скачайте **[DroidShift-arm64.apk](https://github.com/Zaipalks/DroidShift/releases/download/latest-nightly/DroidShift-arm64.apk)** по прямой ссылке выше и установите на Android-смартфон (ARM64).
2. Нажмите **«Выбрать ZIP-прошивку»** и укажите локальный `.zip` файл любой прошивки Android.
3. После распаковки выберите добавленную систему в списке и нажмите **«Пуск»**.
