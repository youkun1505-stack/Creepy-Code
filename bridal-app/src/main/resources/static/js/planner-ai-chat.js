// プランナー向けの AI チャット（P-17）：発言をサーバーに送り、返事を吹き出しに足す（画面は読み込み直さない）
// 会話は保存しない。この画面の中（history）だけに持ち、送るたびにそれまでの会話を一緒に送る
(function () {
    const form = document.getElementById('aiForm');
    if (!form) {
        return;
    }
    const log = document.getElementById('aiLog');
    const input = document.getElementById('aiInput');
    const countNow = document.getElementById('aiCountNow');
    const submitButton = document.getElementById('aiSubmit');
    const pending = document.getElementById('aiPending');
    const errorBox = document.getElementById('aiError');
    const errorMessage = document.getElementById('aiErrorMessage');
    // CSRF トークンは、Spring Security が有効なときだけ画面に入っている
    const csrfToken = document.querySelector('meta[name="_csrf"]');
    const csrfHeader = document.querySelector('meta[name="_csrf_header"]');
    const sendUrl = form.dataset.sendUrl;
    const GENERIC_ERROR = '通信がうまくいかなかったか、サーバーで問題が起きました。もう一度お試しください。';

    // それまでの会話（古い順）。{role: 'USER' または 'AI', content: 本文}。ページを閉じると消える
    const history = [];
    let busy = false;

    // 発言を1件、吹き出しとして一覧の下に足す。本文は textContent で入れる（HTML として解釈しない）
    function addBubble(role, text) {
        const item = document.createElement('li');
        item.className = 'plan-ai__message ' + (role === 'USER' ? 'plan-ai__message--user' : 'plan-ai__message--ai');
        const speaker = document.createElement('p');
        speaker.className = 'plan-ai__speaker';
        speaker.textContent = role === 'USER' ? 'プランナー' : 'AI';
        const body = document.createElement('p');
        body.className = 'plan-ai__text';
        body.textContent = text;
        item.append(speaker, body);
        log.append(item);
        return item;
    }

    function setPending(on) {
        pending.classList.toggle('d-none', !on);
    }

    function setBusy(on) {
        submitButton.disabled = on;
    }

    function hideError() {
        errorBox.classList.add('d-none');
    }

    function showError(message) {
        errorMessage.textContent = message;
        errorBox.classList.remove('d-none');
    }

    function updateCount() {
        countNow.textContent = String(input.value.length);
    }

    // サーバーに頼み、成功したら返事（JSON）を返す。失敗のときは案内を出して null を返す
    async function askAi(content) {
        const headers = { 'Content-Type': 'application/json' };
        if (csrfToken && csrfHeader) {
            headers[csrfHeader.content] = csrfToken.content;
        }
        const response = await fetch(sendUrl, {
            method: 'POST',
            headers: headers,
            // 今回の発言と、それまでの会話（今回の発言はまだ入れない）
            body: JSON.stringify({ content: content, history: history.slice() }),
        });
        // 壊れた応答（JSON として読めない）のときは null になり、汎用の文を出す
        const result = await response.json().catch(function () { return null; });
        if (response.ok && result && result.ok === true && typeof result.reply === 'string') {
            return result;
        }
        if ((response.status === 400 || response.status === 502)
                && result && typeof result.message === 'string' && result.message) {
            showError(result.message);
        } else {
            showError(GENERIC_ERROR);
        }
        return null;
    }

    async function send(content) {
        if (busy) {
            return;
        }
        busy = true;
        setBusy(true);
        hideError();
        setPending(true);
        try {
            const result = await askAi(content);
            if (result) {
                addBubble('USER', content);
                const reply = addBubble('AI', result.reply);
                history.push({ role: 'USER', content: content });
                history.push({ role: 'AI', content: result.reply });
                // 返事を待つあいだに利用者が書き換えていたら、その文は消さない
                if (input.value === content) {
                    input.value = '';
                    updateCount();
                }
                reply.scrollIntoView({ block: 'nearest' });
            }
        } catch (error) {
            showError(GENERIC_ERROR);
        } finally {
            busy = false;
            setBusy(false);
            setPending(false);
        }
    }

    form.addEventListener('submit', function (event) {
        event.preventDefault();
        const content = input.value;
        if (!content.trim()) {
            showError('発言を入力してください。');
            return;
        }
        send(content);
    });

    // 入力欄で Ctrl + Enter（Mac は Command + Enter）を押したら送信する
    input.addEventListener('keydown', function (event) {
        // 日本語入力（IME）の変換確定中の Enter は送信しない
        if (event.isComposing || event.keyCode === 229) {
            return;
        }
        if ((event.ctrlKey || event.metaKey) && event.key === 'Enter') {
            event.preventDefault();
            if (busy || submitButton.disabled) {
                return;
            }
            if (typeof form.requestSubmit === 'function') {
                form.requestSubmit(submitButton);
            } else {
                form.dispatchEvent(new Event('submit', { cancelable: true }));
            }
        }
    });

    input.addEventListener('input', updateCount);
    updateCount();
})();
