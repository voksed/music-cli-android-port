> [!IMPORTANT]
> **Android-версия переехала и теперь называется Prime CD:** https://github.com/voksed/prime-cd-music-player
>
> Этот репозиторий больше не обновляется. Установленное приложение обновится до Prime CD само, с сохранением плейлистов, истории и настроек.

# music-cli + Android

Неофициальный порт [music-cli](https://github.com/noobsera13-hash/music-cli) (автор — noobsera13-hash и контрибьюторы) на Android, вместе с самим терминальным плеером.

- **Терминальный плеер** (Windows и Linux, Rust): быстрый портативный Hi-Res аудиоплеер для терминала (`ratatui` + `symphonia` + `cpal` / `wasapi` + `rustfft`). Код в корне репозитория, история коммитов оригинала сохранена.
- **Android-приложение** (Kotlin, Jetpack Compose, Media3) — в папке [`android/`](android/). Локальная музыка, YouTube Music с «Моей волной» и аккаунтом, интернет-радио, тексты песен караоке, ASCII/Pixel-обложки, FFT-визуализатор, Zen с руками, скачивание треков, bit-perfect на USB-ЦАП и **автообновление из GitHub Releases**.

[![Build & Release](https://github.com/voksed/music-cli-android-port/actions/workflows/build.yml/badge.svg)](https://github.com/voksed/music-cli-android-port/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/voksed/music-cli-android-port)](https://github.com/voksed/music-cli-android-port/releases/latest)

![music-cli demo](assets/demo.gif)

## Android

Скачай [`music-android.apk` из последнего релиза](https://github.com/voksed/music-cli-android-port/releases/latest/download/music-android.apk) и установи его (Android 8.0+; при первой установке разреши установку из этого источника).

Дальше приложение обновляется само: при запуске (не чаще раза в 6 часов) оно смотрит последний релиз на GitHub, предлагает новую версию со списком изменений, скачивает APK и ставит его поверх, сохраняя настройки, вход и избранное. Проверить вручную — «Настройки → Обновления». Подробности о возможностях и сборке — в [android/README.md](android/README.md).

## Терминальный плеер: установка одной командой

### Linux (x86_64)

```sh
curl -fsSL https://raw.githubusercontent.com/voksed/music-cli-android-port/main/install.sh | sh
```

### Arch Linux (x86_64, pacman) (починил многое https://github.com/Namilsk)

Скачай пакет `music-cli-0.3.0-1-x86_64.pkg.tar.zst` и установи его через `pacman`. [Пакет из релиза v0.3.0](https://github.com/noobsera13-hash/music-cli/releases/download/v0.3.0/music-cli-0.3.0-1-x86_64.pkg.tar.zst)

```sh
sudo pacman -U ./music-cli-0.3.0-1-x86_64.pkg.tar.zst
```

### Windows (PowerShell)

```powershell
irm https://raw.githubusercontent.com/voksed/music-cli-android-port/main/install.ps1 | iex
```

### Windows (CMD / Командная строка)

```cmd
powershell -NoProfile -ExecutionPolicy Bypass -Command "irm https://raw.githubusercontent.com/voksed/music-cli-android-port/main/install.ps1 | iex"
```

После установки открывай любой терминал и пиши:

```sh
music
```

- Если открыть терминал прямо внутри папки с музыкой и написать `music`, плеер сразу откроет треки из этой папки.
- Можно передать папку явно: `music ~/Music` (Linux) или `music "D:\Music"` (Windows).
- `F1` «все треки» показывает музыку из всех папок библиотеки без дублей. Из копий выбирается та, что ближе к корню библиотеки.
- `F4` «плейлисты» открывает папки со всеми их треками. Раскладывай музыку по папкам в файловом менеджере.
- `F5` или «Играть папку» запускает открытую папку вместе с подпапками. `Backspace`, `..` и клик по пути ведут назад. Файлы `.m3u` и `.m3u8` открываются в режиме чтения.

### Сборка из исходников на Linux

Нужны `rust` (`cargo`), `pkg-config` и заголовочные файлы ALSA:
- Debian / Ubuntu: `sudo apt install libasound2-dev pkg-config`
- Fedora: `sudo dnf install alsa-lib-devel pkgconf-pkg-config`
- Arch: `sudo pacman -S alsa-lib pkgconf`

```sh
cargo build --release --locked
cp target/release/term-player ~/.local/bin/music
```

## Возможности

- **Hi-Res локальный звук из коробки (один бинарник):** FLAC, WAV, ALAC, MP3, OGG, Opus, AAC/M4A, sinc-ресемплинг (`rubato`), на Linux вывод через ALSA / PipeWire / PulseAudio (F32/F64/I32/I16/U16), на Windows — WASAPI Shared + событийный **WASAPI Exclusive** с выбором ЦАП (`O`).
- **Обложки и визуализация:** `ASCII` (цветные символы), `Pixel` (`▀`) и `HD` (графика Kitty, Sixel или iTerm2 с переходом на Pixel, если терминал её не поддерживает). Режимы `диск` / `3d ось` / `статика` (`V`), анимация сборки частицами, FFT-визуализатор (Вокруг обложки → Столбики → Выкл, клавиша `E`). В режимах «статика» и «3d ось» спектр обрамляет обложку сплошными полосами с градиентом.
- **Вид плеера (`Tab` / `F`):** Split → Обложка + караоке → Обложка | текст → Чистая обложка → Split. Караоке поддерживает подсветку активного слова (`.lrc`, встроенные теги, автопоиск `lrclib.net` + кэш).
- **Стриминг:**
  - **YouTube Music (`2`):** полноэкранный каталог с обложками, поиск треков и альбомов, кнопка **«Моя волна»** с автопродолжением, быстрый запуск, стрим с перемоткой (HTTP Range + LRU), скачивание трека (`D`), автоустановка `yt-dlp` одной кнопкой (`I`), вход в аккаунт через Настройки (`O` — импорт cookies из браузера / `cookies.txt` или OAuth по коду) и управление коллекциями (`F5`).
  - **Интернет-радио (`3`):** 21 кураторская станция (включая Radio Paradise FLAC, SomaFM, Nightride FM, Radio Record) + поиск по `radio-browser.info`, ICY-метаданные, избранное (`B`).

## Основные клавиши

| Клавиша | Действие |
|---|---|
| `Space` | Пауза / Пуск |
| `←` / `→` | Перемотка −10с / +10с |
| `N` / `P` | Следующий / Предыдущий трек |
| `Tab` / `F` | Сменить вид плеера · `Esc` возвращает в Split |
| `V` / `G` / `E` | Режим обложки / ASCII → Pixel → HD / визуализатор |
| `H` / `Р` | Показать или скрыть руки в Zen с обложкой по центру |
| `1` / `2` / `3` | Локальные / YouTube Music / Радио |
| `/` | Поиск · `S` / `Shift+S` — сортировка · `Z` / `R` — `⇄` / `↻` |
| `O` | Настройки (смена папки `C`, выбор ЦАП, WASAPI Shared/Exclusive `M`) |
| `?` / `Q` | Справка / Выход |

## Выпуск новой версии

Релиз собирается GitHub Actions ([`build.yml`](.github/workflows/build.yml)): тесты, CLI для Linux и Windows и подписанный APK, всё прикладывается к релизу. Запустить можно двумя способами:

- тегом: `git tag v0.4.1 && git push origin v0.4.1`;
- кнопкой: Actions → Build & Release → Run workflow → указать версию (например `0.4.1`).

Номер версии берётся из тега: Android получает его как `versionName`, а установленные приложения увидят релиз и предложат обновиться. APK подписывается постоянным ключом из секретов репозитория (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`). Без них релиз не соберётся, потому что APK с другим ключом не встанет поверх установленного.

## Лицензия

MIT, см. [LICENSE](LICENSE). Терминальный плеер — работа noobsera13-hash и контрибьюторов music-cli, Android-порт — voksed.
