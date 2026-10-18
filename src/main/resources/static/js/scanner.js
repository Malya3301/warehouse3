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
 *  - защита от двойного срабатывания: тот же код в течение 1.5 секунд игнорируется;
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
        this.cameraRunning = false;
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
        if (event.key === 'Enter' || event.keyCode === 13) {
            event.preventDefault();
            this.handleValue();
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
        if (this.lastCode === code && (now - this.lastAt) < DUPLICATE_WINDOW_MS) {
            return; // двойное срабатывание — молча игнорируем
        }
        this.lastCode = code;
        this.lastAt = now;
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
    Scanner.prototype.startCamera = function (containerId) {
        var self = this;

        if (!self.canUseCamera()) {
            self.onMessage(CAMERA_INSECURE_MESSAGE, false);
            return;
        }
        if (typeof global.Html5Qrcode === 'undefined') {
            self.onMessage('Не удалось загрузить модуль камеры. Используйте сканер или введите код вручную.', false);
            return;
        }
        if (self.cameraRunning) {
            return;
        }

        var config = { fps: 10 };
        var formats = global.Html5QrcodeSupportedFormats;
        if (formats && formats.CODE_128) {
            // Оправы и ячейки промаркированы Code 128, но оставим и остальные форматы:
            // так камерой читается и QR, если его когда-нибудь напечатают.
            config.formatsToSupport = [
                formats.CODE_128, formats.CODE_39, formats.EAN_13, formats.UPC_A, formats.QR_CODE
            ];
        }
        config.qrbox = function (viewWidth, viewHeight) {
            var width = Math.floor(Math.min(viewWidth, viewHeight) * 0.9);
            return { width: width, height: Math.floor(width * 0.45) };
        };

        self.camera = new global.Html5Qrcode(containerId, /* verbose= */ false);
        self.onMessage('Наведите камеру на штрихкод…', true);

        self.camera.start(
            { facingMode: 'environment' },
            config,
            function (decodedText) {
                self.beep(true);
                self.stopCamera();
                self.handleValue(decodedText);
            },
            function () { /* кадр без кода — обычное дело, молчим */ }
        ).then(function () {
            self.cameraRunning = true;
        }).catch(function (err) {
            self.cameraRunning = false;
            self.onMessage('Не удалось включить камеру: ' + describeCameraError(err), false);
        });
    };

    Scanner.prototype.stopCamera = function () {
        var self = this;
        if (!self.camera) {
            return;
        }
        var instance = self.camera;
        self.camera = null;
        self.cameraRunning = false;
        try {
            instance.stop().then(function () {
                instance.clear();
            }).catch(function () { /* уже остановлена */ });
        } catch (e) { /* камера уже остановлена */ }
    };

    function describeCameraError(err) {
        var text = (err && (err.message || err.toString())) || '';
        if (/NotAllowedError|Permission|denied/i.test(text)) {
            return 'доступ к камере запрещён. Разрешите камеру в браузере.';
        }
        if (/NotFoundError|no camera|Requested device not found/i.test(text)) {
            return 'камера не найдена.';
        }
        return text || 'неизвестная ошибка.';
    }

    global.WScanner = {
        attach: function (inputEl, options) {
            return new Scanner(inputEl, options);
        },
        DUPLICATE_WINDOW_MS: DUPLICATE_WINDOW_MS,
        CAMERA_INSECURE_MESSAGE: CAMERA_INSECURE_MESSAGE
    };
})(window);
