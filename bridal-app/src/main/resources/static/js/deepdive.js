// AIに相談する画面（P-10）：深掘りモードと質問モードの送信・「画像の頼み方を作る」を、サーバーに送って返事を吹き出しに足す（画面は読み込み直さない）
(function () {
    // 右の列（いまのプラン・かんたん質問の答え）の折りたたみ（P-10）。
    // 992px 未満では閉じ、992px 以上では開いたままにし、押しても閉じないようにする。JS が動かないときは HTML の open のまま開いている
    const sideFolds = Array.prototype.slice.call(document.querySelectorAll('.deepdive-answers__fold'));
    const sideNarrow = window.matchMedia('(max-width: 991.98px)');
    function applySideFolds() {
        sideFolds.forEach(function (fold) {
            fold.open = !sideNarrow.matches;
        });
    }
    sideFolds.forEach(function (fold) {
        const summary = fold.querySelector('.deepdive-answers__summary');
        if (summary) {
            // 広い画面では、見出しを押しても開閉しない（キーボードの Enter・Space も、同じ click になるため止まる）
            summary.addEventListener('click', function (event) {
                if (!sideNarrow.matches) {
                    event.preventDefault();
                }
            });
        }
    });
    sideNarrow.addEventListener('change', applySideFolds);
    applySideFolds();

    const form = document.getElementById('chatForm');
    if (!form) {
        return;
    }
    const log = document.getElementById('chatLog');
    const input = document.getElementById('chatInput');
    const countNow = document.getElementById('chatCountNow');
    const submitButton = document.getElementById('chatSubmit');
    // 画像の頼み方のボタンは質問モードだけにある（深掘りモードでは無い）
    const imageButton = document.getElementById('chatImagePrompt');
    const errorBox = document.getElementById('chatError');
    const errorMessage = document.getElementById('chatErrorMessage');
    const retryButton = document.getElementById('chatRetry');
    const fileInput = document.getElementById('chatFile');
    const fileName = document.getElementById('chatFileName');
    const fileClear = document.getElementById('chatFileClear');
    const skipButton = document.getElementById('chatSkip');
    const restartButton = document.getElementById('chatRestart');
    const inputArea = document.getElementById('chatInputArea');
    const finishBox = document.getElementById('chatFinish');
    // 履歴が無いときの案内。最初の発言が入ったら取り除く
    let guide = document.getElementById('chatGuide');
    // CSRF トークンは、Spring Security が有効なときだけ画面に入っている
    const csrfToken = document.querySelector('meta[name="_csrf"]');
    const csrfHeader = document.querySelector('meta[name="_csrf_header"]');
    // 画面の状態（サーバーが画面を出したときの値）
    const deepMode = form.dataset.mode === 'deepdive';
    const needsFirst = form.dataset.needsFirst === 'true';
    const skipText = form.dataset.skipText || '';
    const urls = {
        messages: form.dataset.messagesUrl,
        answers: form.dataset.answersUrl,
        skip: form.dataset.skipUrl,
        start: form.dataset.startUrl,
        imagePrompt: form.dataset.imagePromptUrl,
    };
    // 画像の頼み方を頼んだときに、利用者側の発言として出す文（保存される文と同じ）
    const IMAGE_PROMPT_TEXT = '（画像の頼み方を作ってください）';
    const GENERIC_ERROR = '通信がうまくいかなかったか、サーバーで問題が起きました。もう一度お試しください。';
    const GIVE_UP_ERROR = 'AI の返事を作れませんでした。お手数ですが、プランナーにプランの作成をご依頼ください。';
    const COPY_DONE = 'コピーしました。この文章を画像を作れる AI に貼ってください。';
    const COPY_ERROR = 'コピーできませんでした。文章を選んで、手動でコピーしてください。';
    // 添付の上限と種類（サーバーでも同じ確認をする。ここは送る前に案内を出すためのもの）
    const MAX_FILE_BYTES = 10 * 1024 * 1024;
    const ACCEPTED_TYPES = ['image/png', 'image/jpeg', 'application/pdf'];
    const FILE_TYPE_ERROR = 'ファイルは PNG・JPEG・PDF のどれかを選んでください。';
    const FILE_SIZE_ERROR = 'ファイルは10MB以下にしてください。';
    const FILE_EMPTY_ERROR = '中身が空のファイルは送れません。別のファイルを選んでください。';

    let busy = false;
    // 返事を待つあいだの「考えています」の吹き出し（待っていないときは null）
    let waitingItem = null;
    // やり直しのときに同じ送信をもう一度行うため、直前の送信の中身（関数）を覚えておく
    // （画像の頼み方も同じ仕組みで、やり直しでは同じ頼み方をもう一度頼む）
    let retryAction = null;

    // 発言を1件、吹き出しとして一覧の下に足す。本文は textContent で入れる（HTML として解釈しない）
    // note を渡したときは、吹き出しの下に案内の文を添える（保存できなかった旨など）
    // copyable が true のときは、吹き出しに「文章をコピー」を付ける（画像の頼み方の返事に使う）
    function addBubble(role, text, note, copyable) {
        const item = document.createElement('li');
        item.className = 'deepdive-message ' + (role === 'USER' ? 'deepdive-message--user' : 'deepdive-message--ai');
        const bubble = document.createElement('div');
        bubble.className = 'deepdive-message__bubble';
        const speaker = document.createElement('p');
        speaker.className = 'deepdive-message__speaker';
        speaker.textContent = role === 'USER' ? 'あなた' : 'AI';
        const body = document.createElement('p');
        body.className = 'deepdive-message__text';
        body.textContent = text;
        bubble.append(speaker, body);
        if (copyable) {
            bubble.append(buildCopyArea(text));
        }
        if (note) {
            const noteElement = document.createElement('p');
            noteElement.className = 'deepdive-message__notice';
            noteElement.setAttribute('role', 'status');
            noteElement.textContent = note;
            bubble.append(noteElement);
        }
        item.append(bubble);
        log.append(item);
        return item;
    }

    // 「文章をコピー」のボタンと、コピーできたかを知らせる行
    function buildCopyArea(text) {
        const area = document.createElement('div');
        area.className = 'deepdive-message__copy';
        const button = document.createElement('button');
        button.type = 'button';
        button.className = 'deepdive-message__copy-button';
        button.textContent = '文章をコピー';
        const status = document.createElement('p');
        status.className = 'deepdive-message__copy-status';
        status.setAttribute('role', 'status');
        button.addEventListener('click', function () {
            copyText(text, status);
        });
        area.append(button, status);
        return area;
    }

    // 文章をクリップボードへ入れる。使えない環境（http の画面など）や失敗のときは、案内を出す
    function copyText(text, status) {
        const fail = function () {
            status.textContent = COPY_ERROR;
        };
        if (!navigator.clipboard || typeof navigator.clipboard.writeText !== 'function') {
            fail();
            return;
        }
        let copying;
        try {
            copying = navigator.clipboard.writeText(text);
        } catch (error) {
            fail();
            return;
        }
        copying.then(function () {
            status.textContent = COPY_DONE;
        }, fail);
    }

    // スマホの幅（common.css の P-10 のスマホの指定と同じ境目）
    const narrowScreen = window.matchMedia('(max-width: 575.98px)');

    // 新しい発言が見えるようにする。
    // 広い画面：一覧の中をスクロールして、一番下を見せる。
    // スマホ：一覧は中でスクロールしない（ページ全体で1本）ので、ページを動かして item を見せる。
    //         narrowBlock は、スマホで item をどこに置くか（省略時は画面の上。送信の「考えています」は真ん中）。
    //         読み込んだ直後（item が無いとき）は、AI の利用の説明が見えるよう、ページは動かさない
    function scrollToLatest(item, narrowBlock) {
        if (!narrowScreen.matches) {
            log.scrollTop = log.scrollHeight;
            return;
        }
        if (item) {
            item.scrollIntoView({ block: narrowBlock || 'start' });
        }
    }

    function hideGuide() {
        if (guide) {
            guide.remove();
            guide = null;
        }
    }

    // 返事を待つあいだ、会話の一番下に AI の吹き出しの形で「考えています」を出す。
    // 読み上げソフトには「考えています」と伝える（点の動きは読まない）。動きは CSS で付け、動きを減らす設定では止める
    function addWaiting() {
        const item = document.createElement('li');
        item.className = 'deepdive-message deepdive-message--ai deepdive-message--waiting';
        const bubble = document.createElement('div');
        bubble.className = 'deepdive-message__bubble';
        const speaker = document.createElement('p');
        speaker.className = 'deepdive-message__speaker';
        speaker.textContent = 'AI';
        const body = document.createElement('p');
        body.className = 'deepdive-message__text';
        body.setAttribute('role', 'status');
        body.append('考えています');
        const dots = document.createElement('span');
        dots.className = 'deepdive-message__dots';
        dots.setAttribute('aria-hidden', 'true');
        for (let i = 0; i < 3; i++) {
            const dot = document.createElement('span');
            dot.textContent = '.';
            dots.append(dot);
        }
        body.append(dots);
        bubble.append(speaker, body);
        item.append(bubble);
        log.append(item);
        waitingItem = item;
        return item;
    }

    // 「考えています」を外す（返事が来たとき・失敗したとき）。無ければ何もしない
    function removeWaiting() {
        if (waitingItem) {
            waitingItem.remove();
            waitingItem = null;
        }
    }

    // 利用者の発言を先に会話へ出す。最初の発言なら、履歴の案内を取る
    function addUserBubble(text) {
        hideGuide();
        return addBubble('USER', text);
    }

    // 送る文を入力欄から外す。欄に、送る文のあとに新しく書かれた文があれば、その文は残す
    function takeSentText(content) {
        if (input.value === content) {
            input.value = '';
        } else if (input.value.indexOf(content + '\n') === 0) {
            input.value = input.value.slice(content.length + 1);
        }
        updateCount();
    }

    // 送れなかった文を入力欄に戻す。欄に新しく書かれた文があれば、その前に付けて消さない
    function restoreSentText(content) {
        input.value = input.value === '' ? content : content + '\n' + input.value;
        updateCount();
    }

    // 先に出した利用者の発言を消す（送れなかったとき）。restoreText があれば、その文を入力欄に戻す
    // （画像の頼み方のように入力欄から送らないものは restoreText を渡さない）
    function undoSent(item, restoreText) {
        if (item) {
            item.remove();
        }
        if (restoreText) {
            restoreSentText(restoreText);
        }
    }

    function hideError() {
        errorBox.classList.add('d-none');
    }

    // 失敗の表示。showRetry が true のときだけ「やり直す」を出す
    function showError(message, showRetry) {
        errorMessage.textContent = message;
        retryButton.classList.toggle('d-none', !showRetry);
        errorBox.classList.remove('d-none');
    }

    // 送信のあいだは、送信・次の質問へ・もう一度深掘りする・画像の頼み方を押せないようにする
    function setBusy(on) {
        submitButton.disabled = on;
        if (skipButton) {
            skipButton.disabled = on;
        }
        if (restartButton) {
            restartButton.disabled = on;
        }
        if (imageButton) {
            imageButton.disabled = on;
        }
    }

    // 回が終わったとき（まとめのあと）は入力欄を隠し、［もう一度深掘りする］を出す。回が始まれば入力欄を出す
    function setFinished(finished) {
        if (!deepMode) {
            return;
        }
        inputArea.classList.toggle('d-none', finished);
        finishBox.classList.toggle('d-none', !finished);
    }

    function updateCount() {
        countNow.textContent = String(input.value.length);
    }

    // 選ばれているファイル（無いときは null）
    function selectedFile() {
        return fileInput.files && fileInput.files.length > 0 ? fileInput.files[0] : null;
    }

    // 送る前の確認。問題があれば案内の文を返し、問題が無ければ空の文字を返す
    function checkFile(file) {
        if (!file) {
            return '';
        }
        if (ACCEPTED_TYPES.indexOf(file.type) === -1) {
            return FILE_TYPE_ERROR;
        }
        if (file.size === 0) {
            return FILE_EMPTY_ERROR;
        }
        if (file.size > MAX_FILE_BYTES) {
            return FILE_SIZE_ERROR;
        }
        return '';
    }

    // 選んだファイル名と、取り消しのボタンの表示を、選ばれている状態に合わせる
    function updateFileView() {
        const file = selectedFile();
        fileName.textContent = file ? file.name : '選ばれていません';
        fileClear.classList.toggle('d-none', !file);
    }

    // 添付を空にする。古い失敗の「やり直す」は消し、覚えておいた送信も外す（外したファイルが後から送られないように）
    function clearFile() {
        fileInput.value = '';
        retryAction = null;
        hideError();
        updateFileView();
    }

    // asJson が true のときだけ JSON の Content-Type を付ける（FormData のときはブラウザに任せる）
    function buildHeaders(asJson) {
        const headers = {};
        if (asJson) {
            headers['Content-Type'] = 'application/json';
        }
        if (csrfToken && csrfHeader) {
            headers[csrfHeader.content] = csrfToken.content;
        }
        return headers;
    }

    // 添付があるときの送信内容（content と file の2つ）
    function buildFormData(content, file) {
        const data = new FormData();
        data.append('content', content);
        data.append('file', file, file.name);
        return data;
    }

    // 1回の送信を行う。task は送信の中身（非同期の関数）。「やり直す」は同じ task をもう一度行う。
    // task は、利用者の発言を最初に会話へ出す（同期の部分）。その後ろに「考えています」を出すので、発言の下に並ぶ
    function runTask(task) {
        if (busy) {
            return;
        }
        busy = true;
        retryAction = task;
        setBusy(true);
        hideError();
        const running = task();
        scrollToLatest(addWaiting(), 'center');
        running.catch(function () {
            showError(GENERIC_ERROR, true);
        }).finally(function () {
            busy = false;
            setBusy(false);
            removeWaiting();
        });
    }

    // サーバーへ送って、応答の JSON を読む。壊れた応答（JSON として読めない）のときは result が null になる
    async function post(url, body, asJson) {
        const response = await fetch(url, {
            method: 'POST',
            headers: buildHeaders(asJson),
            body: body,
        });
        const result = await response.json().catch(function () { return null; });
        return { response: response, result: result };
    }

    // 先に出した利用者の発言（userItem。無いときは null）を付けて送る。送れなかったとき（通信の失敗も含む）は、
    // 発言を消し、restoreText があれば入力欄に戻す。成功のときは応答の JSON を返し、失敗のときは案内を出して null を返す
    async function postShown(userItem, restoreText, url, body, asJson) {
        let sent;
        try {
            sent = await post(url, body, asJson);
        } catch (error) {
            undoSent(userItem, restoreText);
            throw error;
        }
        if (!isSuccess(sent.response, sent.result)) {
            undoSent(userItem, restoreText);
            showFailure(sent.response, sent.result);
            return null;
        }
        return sent.result;
    }

    function isSuccess(response, result) {
        return response.ok && result && result.ok === true && typeof result.reply === 'string';
    }

    // 失敗のときの案内。409 は画面を読み直してもらう（やり直しはしない）
    function showFailure(response, result) {
        if (response.status === 409 && result && typeof result.message === 'string') {
            showError(result.message, false);
        } else if (response.status === 502 && result && result.giveUp === true) {
            // 何度も失敗したときは、やり直しではなくプランナーへの依頼を案内する
            showError(GIVE_UP_ERROR, false);
        } else if ((response.status === 400 || response.status === 502)
                && result && typeof result.message === 'string' && result.message) {
            showError(result.message, true);
        } else {
            showError(GENERIC_ERROR, true);
        }
    }

    // AI の返事を吹き出しに足し、回が終わったかで画面を切り替える。
    // 先に「考えています」を外すので、返事は同じ位置に出る。copyable が true のときは、返事の吹き出しに「文章をコピー」を付ける（画像の頼み方）
    function applyReply(result, copyable) {
        removeWaiting();
        // 保存できなかったときは、返事の吹き出しに案内を添える
        const notice = result.saved === false && typeof result.notice === 'string' ? result.notice : null;
        const reply = addBubble('AI', result.reply, notice, copyable === true);
        hideGuide();
        setFinished(result.done === true);
        scrollToLatest(reply);
    }

    // 発言（と任意で添付ファイル1件）を送る。深掘りモードなら答えとして、質問モードなら質問として送る
    function sendMessage(content, file) {
        runTask(async function () {
            const url = deepMode ? urls.answers : urls.messages;
            const body = file ? buildFormData(content, file) : JSON.stringify({ content: content });
            // 履歴と同じ形で、添付があれば「（添付：ファイル名）」を発言の後ろに付けて出す
            const shown = file ? content + '\n（添付：' + file.name + '）' : content;
            // 先に自分の発言を出し、入力欄を空にする（やり直しのときも、同じ手順でもう一度行う）
            const userItem = addUserBubble(shown);
            takeSentText(content);
            const result = await postShown(userItem, content, url, body, !file);
            if (!result) {
                return;
            }
            applyReply(result);
            // 送ったファイルは空にする（返事を待つあいだに選び直されていたら、その選択は消さない）
            if (file && selectedFile() === file) {
                clearFile();
            }
        });
    }

    // 「画像の頼み方を作る」：AI に文章を作ってもらい、利用者の文（保存される文と同じ）と AI の返事（コピーできる）を会話に足す。
    // 入力欄や添付には触らない（書きかけの相談は残す）。失敗・やり直しは、ほかの送信と同じ扱い
    function requestImagePrompt() {
        runTask(async function () {
            const userItem = addUserBubble(IMAGE_PROMPT_TEXT);
            const result = await postShown(userItem, null, urls.imagePrompt, '', false);
            if (!result) {
                return;
            }
            applyReply(result, true);
        });
    }

    // 深掘りの1問目を頼む（回が無いときの自動と、［もう一度深掘りする］）
    function startQuestion() {
        runTask(async function () {
            const result = await postShown(null, null, urls.start, '', false);
            if (!result) {
                return;
            }
            applyReply(result);
        });
    }

    // ［次の質問へ］：今の質問を飛ばして、別の話題の次の質問を出してもらう。
    // skipText があれば、先に利用者の吹き出しとして出す
    function skipQuestion() {
        runTask(async function () {
            const userItem = skipText ? addUserBubble(skipText) : null;
            const result = await postShown(userItem, null, urls.skip, '', false);
            if (!result) {
                return;
            }
            applyReply(result);
        });
    }

    form.addEventListener('submit', function (event) {
        event.preventDefault();
        const content = input.value;
        if (!content.trim()) {
            showError('発言を入力してください。', false);
            return;
        }
        const file = selectedFile();
        const problem = checkFile(file);
        if (problem) {
            // 種類や大きさが合わないファイルは送らず、案内を出す
            showError(problem, false);
            return;
        }
        sendMessage(content, file);
    });

    if (imageButton) {
        imageButton.addEventListener('click', function () {
            requestImagePrompt();
        });
    }

    retryButton.addEventListener('click', function () {
        if (retryAction) {
            runTask(retryAction);
        }
    });

    if (skipButton) {
        skipButton.addEventListener('click', function () {
            skipQuestion();
        });
    }

    if (restartButton) {
        restartButton.addEventListener('click', function () {
            startQuestion();
        });
    }

    // ファイルを選んだとき：送れない種類・大きさなら案内を出し、欄から外す（送らせない）
    fileInput.addEventListener('change', function () {
        const problem = checkFile(selectedFile());
        if (problem) {
            clearFile();
            showError(problem, false);
            return;
        }
        // 別のファイルを選び直したときも、古い失敗の「やり直す」は消す（覚えていた送信は外す）
        retryAction = null;
        hideError();
        updateFileView();
    });

    fileClear.addEventListener('click', function () {
        clearFile();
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
    updateFileView();
    // 深掘りモードで回が無いときは、1問目を自動で頼む（画面を開いたとき・切り替えたとき）
    if (deepMode && needsFirst) {
        startQuestion();
    }
    scrollToLatest();
})();
