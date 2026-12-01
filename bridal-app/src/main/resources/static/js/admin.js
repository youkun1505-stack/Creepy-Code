// 管理者ダッシュボード（P-18）：左のタブで行き先の中身を切り替える
//   ・JavaScript が動いたときだけ、タブの一覧を出し（is-ready）、選ばれていない中身を hidden で隠す
//     動かないときは何も書き換えないので、4つの中身がすべて縦に並んで見える
//   ・タブは WAI-ARIA の縦のタブの作り。選んだタブだけ tabindex=0、ほかは -1 にして、Tab キーで4つを順に止まらないようにする
//   ・上下の矢印キーで移動するとき、移動先のタブをそのまま選ぶ（押さなくても中身が変わる）。Home・End で先頭・末尾へ行く
document.querySelectorAll('[data-admin-tabs]').forEach((root) => {
    const tabs = Array.from(root.querySelectorAll('[role="tab"]'));
    if (tabs.length === 0) {
        return;
    }

    // 中身を隠す前に、タブの一覧を出せる状態にする（CSS は is-ready があるときだけ一覧を出す）
    root.classList.add('is-ready');

    // 選んだタブと対応する中身だけを表示し、ほかは隠す
    const selectTab = (target, moveFocus) => {
        tabs.forEach((tab) => {
            const selected = tab === target;
            tab.setAttribute('aria-selected', String(selected));
            tab.tabIndex = selected ? 0 : -1;

            const panel = document.getElementById(tab.getAttribute('aria-controls'));
            if (panel) {
                panel.hidden = !selected;
            }
        });

        if (moveFocus) {
            target.focus();
        }
    };

    // 最初は HTML で aria-selected="true" のタブ（P-19）を選ぶ。付いていなければ先頭を選ぶ
    const initial = tabs.find((tab) => tab.getAttribute('aria-selected') === 'true') || tabs[0];
    selectTab(initial, false);

    tabs.forEach((tab, index) => {
        tab.addEventListener('click', () => {
            selectTab(tab, false);
        });

        tab.addEventListener('keydown', (event) => {
            let nextIndex = null;

            // 縦のタブなので、上下の矢印で移動する。先頭・末尾は Home・End で移る
            if (event.key === 'ArrowDown') {
                nextIndex = (index + 1) % tabs.length;
            } else if (event.key === 'ArrowUp') {
                nextIndex = (index - 1 + tabs.length) % tabs.length;
            } else if (event.key === 'Home') {
                nextIndex = 0;
            } else if (event.key === 'End') {
                nextIndex = tabs.length - 1;
            }

            if (nextIndex === null) {
                return;
            }

            // 矢印やHomeでページが動かないように、既定の動きを止める
            event.preventDefault();
            selectTab(tabs[nextIndex], true);
        });
    });
});

// 会員の削除（P-19 の詳細）：data-confirm のある form は、送る前に確認を出す
//   ・「キャンセル」を選んだら送らない。OK を選んだときだけ送る
//   ・JavaScript が動かないときは確認が出ないので、そのまま送られる（画面の文言で注意を書いている）
document.querySelectorAll('form[data-confirm]').forEach((form) => {
    form.addEventListener('submit', (event) => {
        if (!window.confirm(form.dataset.confirm)) {
            event.preventDefault();
        }
    });
});
