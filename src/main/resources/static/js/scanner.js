/*
 * scanner.js — общий модуль сканирования (шаг 6).
 *
 * Подключается на любой странице, где есть поле штрихкода:
 *   <script th:src="@{/js/scanner.js}"></script>
 *   const scanner = WScanner.attach(document.getElementById('scanInput'), {
 *       onScan: function (code) { ... }
 *   });
 *
 * Что умеет:
 *  - USB-сканер работает как клавиатура: набирает цифры и жмёт Enter — модуль ловит Enter,
 *    отдаёт код в колбэк, очищает поле и возвращает в него фокус;
 *  - защита от повторного кадра камеры. Клавиатурный ввод проводится по каждому Enter;
 *  - звук через Web Audio API (без внешних файлов): короткий «пик» на успех, низкий на ошибку;
 *  - камера телефона (html5-qrcode, файл лежит локально в static/js). Работает только
 *    по HTTPS или на localhost — по обычному http камера не запускается, показывается
 *    понятное сообщение.
 */
(function (global) {
    'use strict';

    /** Одинаковый код, пришедший дважды за это время, считается двойным срабатыванием. */
    var DUPLICATE_WINDOW_MS = 1500;

    var CAMERA_INSECURE_MESSAGE =
        'Камера работает только по защищённому адресу. Пока используйте сканер или введите код вручную.';

    function Scanner(inputEl, options) {
        this.input = inputEl;
        this.options = options || {};
        this.onScan = this.options.onScan || function () {};
        this.onMessage = this.options.onMessage || function () {};
        this.lastCode = null;
        this.lastAt = 0;
        this.audioCtx = null;
        this.camera = null;
        this.cameraStarting = null;
        this.cameraStopping = false;
        this._onKeyDown = this._onKeyDown.bind(this);
        this.input.addEventListener('keydown', this._onKeyDown);
    }

    /** Возвращает курсор в поле ввода — кладовщик всегда готов сканировать (сам, без поиска мыши). */
    Scanner.prototype.focus = function () {
        var self = this;
        // Откладываем на следующий тик: сразу после клика по кнопке браузер сам ставит фокус.
        global.setTimeout(function () {
            try {
                self.input.focus();
                var v = self.input.value;
                self.input.setSelectionRange(v.length, v.length);
            } catch (e) { /* поле могло исчезнуть со страницы — не страшно */ }
        }, 0);
    };

    Scanner.prototype._onKeyDown = function (event) {
        if (event.key === 'Enter' && !event.isComposing) {
            event.preventDefault();
            if (!event.repeat) this.handleValue();
        }
    };

    /** Ручная отправка значения поля (кнопка «Проверить» или камера). */
    Scanner.prototype.handleValue = function (rawValue) {
        var code = (rawValue != null ? String(rawValue) : (this.input.value || '')).trim();
        this.input.value = '';
        if (!code) {
            return;
        }
        var now = Date.now();
        if (rawValue != null) {
            if (this.lastCode === code && (now - this.lastAt) < DUPLICATE_WINDOW_MS) return;
            this.lastCode = code;
            this.lastAt = now;
        }
        this.onScan(code);
    };

    /** Короткий звук: успех — высокий, ошибка — низкий. Файлов нет, всё через Web Audio API. */
    Scanner.prototype.beep = function (ok) {
        try {
            var Ctx = global.AudioContext || global.webkitAudioContext;
            if (!Ctx) {
                return;
            }
            if (!this.audioCtx) {
                this.audioCtx = new Ctx();
            }
            var ctx = this.audioCtx;
            if (ctx.state === 'suspended' && ctx.resume) {
                ctx.resume();
            }
            var osc = ctx.createOscillator();
            var gain = ctx.createGain();
            osc.connect(gain);
            gain.connect(ctx.destination);
            osc.type = 'square';
            var duration = ok ? 0.09 : 0.28;
            osc.frequency.value = ok ? 1250 : 280;
            gain.gain.setValueAtTime(ok ? 0.07 : 0.12, ctx.currentTime);
            gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + duration);
            osc.start(ctx.currentTime);
            osc.stop(ctx.currentTime + duration);
        } catch (e) {
            // звук — вспомогательная функция, из-за него работа ломаться не должна
        }
    };

    /** Камера доступна только по HTTPS или на localhost (ограничение браузеров). */
    Scanner.prototype.canUseCamera = function () {
        var host = global.location.hostname;
        var isLocalhost = host === 'localhost' || host === '127.0.0.1' || host === '[::1]' || host === '::1';
        return global.isSecureContext === true || isLocalhost;
    };

    /**
     * Включает сканирование камерой телефона.
     * @param containerId id блока, внутри которого будет окно камеры
     */
    Scanner.prototype.toggleCamera = function (box, button) {
        var self = this;
        if (self.camera) {
            self.stopCamera();
            return;
        }

        if (!self.canUseCamera()) {
            self.onMessage(CAMERA_INSECURE_MESSAGE, false);
            return;
        }
        if (typeof global.Html5Qrcode === 'undefined') {
            self.onMessage('Не удалось загрузить модуль камеры. Используйте сканер или введите код вручную.', false);
            return;
        }
        var config = { fps: 10 };
        var formats = global.Html5QrcodeSupportedFormats;
        var decoderConfig = formats ? { formatsToSupport: [formats.CODE_128] } : false;
        config.qrbox = function (viewWidth, viewHeight) {
            var width = Math.floor(Math.min(viewWidth, viewHeight) * 0.9);
            return { width: width, height: Math.floor(width * 0.45) };
        };

        box.innerHTML = '<div id="cameraReader" class="border rounded bg-white"></div>';
        button.textContent = '⏹ Остановить камеру';
        button.setAttribute('aria-pressed', 'true');
        self.cameraBox = box;
        self.cameraButton = button;
        self.lastCode = null;
        try {
            self.camera = new global.Html5Qrcode('cameraReader', decoderConfig);
        } catch (err) {
            self.resetCamera();
            self.onMessage('Не удалось включить камеру: ' + describeCameraError(err), false);
            return;
        }
        self.onMessage('Наведите камеру на штрихкод…', true);

        var camera = self.camera;
        self.cameraStarting = Promise.resolve().then(function () { return camera.start(
            { facingMode: 'environment' },
            config,
            function (decodedText) {
                if (self.cameraStopping || self.camera !== camera) return;
                self.stopCamera();
                self.handleValue(decodedText);
            },
            function () { /* кадр без кода — обычное дело, молчим */ }
        ); });
        self.cameraStarting.catch(function (err) {
            if (!self.cameraStopping) {
                self.resetCamera();
                self.onMessage('Не удалось включить камеру: ' + describeCameraError(err), false);
            }
        });
    };

    Scanner.prototype.stopCamera = function () {
        var self = this;
        if (!self.camera || self.cameraStopping) {
            return;
        }
        var instance = self.camera;
        self.cameraStopping = true;
        self.cameraButton.disabled = true;
        return self.cameraStarting.then(function () { return instance.stop(); })
            .then(function () { instance.clear(); })
            .catch(function () { /* запуск мог быть отменён браузером */ })
            .finally(function () { self.resetCamera(); });
    };

    Scanner.prototype.resetCamera = function () {
        this.cameraBox.replaceChildren();
        this.cameraButton.textContent = '📷 Сканировать камерой';
        this.cameraButton.setAttribute('aria-pressed', 'false');
        this.cameraButton.disabled = false;
        this.camera = null;
        this.cameraStarting = null;
        this.cameraStopping = false;
    };

    function describeCameraError(err) {
        var text = (err && (err.message || err.toString())) || '';
        if (/NotAllowedError|Permission|denied/i.test(text)) {
            return 'доступ к камере запрещён. Разрешите камеру в браузере.';
        }
        if (/NotFoundError|no camera|Requested device not found/i.test(text)) {
            return 'камера не найдена.';
        }
        return 'проверьте, что камера доступна, и попробуйте ещё раз.';
    }

    global.WScanner = {
        attach: function (inputEl, options) {
            var scanner = new Scanner(inputEl, options);
            global.addEventListener('pagehide', function () { scanner.stopCamera(); });
            return scanner;
        },
        DUPLICATE_WINDOW_MS: DUPLICATE_WINDOW_MS,
        CAMERA_INSECURE_MESSAGE: CAMERA_INSECURE_MESSAGE
    };
})(window);
