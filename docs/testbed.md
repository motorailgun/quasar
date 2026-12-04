# testbed: 動作確認用の連合環境の使い方

`testbed/` は Docker の中に Mastodon を 4 台と Misskey を 1 台立てて互いに連合させ、bots が投稿・リアクションし合う環境。
自分の管理下にない実サーバで条件に合う投稿を探したり、版ごとの API の違いを確かめたりする代わりに使う。
環境そのものの構成 (compose・CA・アカウント・bots の中身) は [testbed/README.md](../testbed/README.md)。
ここには、Quasar の開発で使うときの設定とセットアップの手順をまとめる。

| ドメイン | 版 (`testbed/.env`) |
| --- | --- |
| `alpha.quasar.test` | main の nightly を日付で固定 (`ALPHA_TAG`。alpha は版で tag されない) |
| `v5.quasar.test` | 5.0 系 (`V5_TAG`) |
| `stable.quasar.test` | 4.7 系 (`STABLE_TAG`。5.0 より前の最新安定版) |
| `legacy.quasar.test` | 3.5.19 (`LEGACY_TAG`) |
| `misskey.quasar.test` | Misskey (`MISSKEY_TAG`)。Mastodon 以外から届くポストの確かめ用 (ログインはしない) |

## 前提

* Docker (compose v2)。ホストの `127.0.0.1:443` (proxy) と `127.0.0.1:53` (端末用の DNS) を使うので、空いていること。
  ポートを変えるなら `.env` の `TESTBED_BIND` / `TESTBED_HTTPS_PORT`。DNS の 53 は変えられない
  (エミュレーターの `-dns-server` はポートを指定できない)。
* エミュレーター (macOS の開発機は AVD `Pixel_10a`、Linux (Proxmox の LXC) の開発機は `small_phone`)。PlayStore のイメージは
  root を取れず `/etc/hosts` を書けないので、名前解決は testbed の DNS を使う。
* 初回の `up` はイメージの取得 + DB の初期化で 10 分を超えることがある (イメージの一部が手元にあった LXC では約 6 分)。
  エージェントから走らせるときはバックグラウンドで。
* メモリ: 全サービス + エミュレーター (3GB の AVD) で使用 約 9GB。足りなければ `up` の後で使わないサーバを止める
  (下記「メモリを抑える」)。
* ホストの 53 番: systemd-resolved は `127.0.0.53` / `127.0.0.54` で待ち受けるので、testbed の DNS (`127.0.0.1:53`) とはぶつからない。

## 設定 (`testbed/.env`)

| 項目 | 意味 |
| --- | --- |
| `ALPHA_TAG` / `V5_TAG` / `STABLE_TAG` / `LEGACY_TAG` | 各サーバのイメージの tag。書き換えて `./testbed.sh up` で入れ替わる (既存の DB には `db:migrate`。後から足したサーバのロール・DB も `up` が作る) |
| `TESTBED_BIND` / `TESTBED_HTTPS_PORT` | proxy (HTTPS) と DNS を公開するアドレス・ポート。外に出したくなければ `127.0.0.1` のまま |
| `DEVICE_HOST_ADDR` | 端末から見たホストのアドレス。DNS が `*.quasar.test` をここに向ける。エミュレーターは `10.0.2.2` |
| `BOT_INTERVAL` | bots の動作間隔 (秒、既定 12)。変えたら `./testbed.sh bots start` で作り直される |

## 環境を立てる

```sh
cd testbed
./testbed.sh up            # 初期化 (CA・秘密の値) → DB → 起動 → アカウント作成 → 全員を相互フォロー。何度走らせてもよい
./testbed.sh bots start    # 自動投稿を始める (stop / logs / burst [N])
./testbed.sh accounts      # アカウント・ID・トークンの一覧
./testbed.sh down          # 止める (データは残る)
./testbed.sh reset         # データ・CA・トークンを全部消す (端末の CA も入れ直しになる)
```

* アカウントは各サーバに `user1`〜`user10`。ログインはメール `userN@<domain>` / パスワード `quasar-testbed`。
  `user10` は鍵アカウント、`user9` は bot。カスタム絵文字 `:quasar:` `:testbed:` `:blobok:`。
* ホストから API を叩くときは名前を proxy に向ける (ホストの DNS は `*.quasar.test` を知らない。CA も自前):
  `curl -sk --resolve legacy.quasar.test:443:127.0.0.1 https://legacy.quasar.test/api/v1/timelines/public?local=true`
  * 投稿等はトークン (`./testbed.sh accounts`) を付ける:
    `curl -sk --resolve stable.quasar.test:443:127.0.0.1 -H "Authorization: Bearer $TOKEN" --data-urlencode "status=..." https://stable.quasar.test/api/v1/statuses`

### メモリを抑える

`up` は全サーバを立てる。確かめに使わないサーバは、`up` が終わった後で止めてよい (次の `up` でまた立つ):

```sh
cd testbed
docker compose stop alpha-web alpha-sidekiq alpha-streaming alpha-redis \
    legacy-web legacy-sidekiq legacy-streaming legacy-redis misskey misskey-redis
```

stable だけ + エミュレーターなら空きは 9〜10GB 程度残った (16GB の LXC)。

## エミュレーターから繋ぐ

1. **DNS 付きで起動する** (毎回):
   `~/Android/Sdk/emulator/emulator -avd Pixel_10a -dns-server 127.0.0.1 -no-snapshot-save -no-audio -no-boot-anim`
   (`-no-window` も可)。`adb shell ping -c1 legacy.quasar.test` が `10.0.2.2` を返せば OK。
   `-dns-server` 無しで起動したエミュレーターは起動し直す必要がある。
   * LXC (画面・GPU なし) では `android emulator start` は `-dns-server` を渡せないので、直に起動する (バックグラウンドで):
     `~/Android/Sdk/emulator/emulator -avd small_phone -no-window -no-audio -no-boot-anim -no-snapshot-save -gpu swiftshader_indirect -dns-server 127.0.0.1`
2. **CA を入れる** (初回と `reset` の後。AVD に残る。`small_phone` は入れてあり、PIN は `1234`):
   * CA のインストールには画面ロックが要る: `adb shell locksettings set-pin 1234` (testbed 用の AVD は PIN `1234`)。
   * `adb push testbed/state/certs/ca.der /sdcard/Download/`
   * 設定 > セキュリティとプライバシー > その他のセキュリティ設定 > 暗号化と認証情報 > 証明書のインストール > CA 証明書
     → 警告を進めて `ca.der` を選ぶ。元の画面に戻れば入っている。
     * 設定の検索で「CA certificate」と入れても辿り着ける (→ Install anyway → PIN → `ca.der`)。
     * 警告の画面 (`InstallCaCertificateWarning`) は exported でないので、`am start` で直に開くことはできない。
   * Play の無いイメージ (google_apis) なら `adb root` が使えるので、画面を操作せずにユーザーの CA の置き場所へ直に置ける
     (置いたら再起動する):
     ```
     adb root
     h=$(openssl x509 -subject_hash_old -noout -in testbed/state/certs/ca.crt)
     openssl x509 -in testbed/state/certs/ca.crt -outform PEM > /tmp/$h.0
     adb shell mkdir -p /data/misc/user/0/cacerts-added
     adb push /tmp/$h.0 /data/misc/user/0/cacerts-added/
     adb shell "chown -R system:system /data/misc/user/0/cacerts-added && chmod 755 /data/misc/user/0/cacerts-added && chmod 644 /data/misc/user/0/cacerts-added/* && restorecon -R /data/misc/user/0/cacerts-added"
     adb reboot
     ```
3. debug ビルドを入れ、サーバに `legacy.quasar.test` 等を入れてログイン。認可は Chrome の Custom Tab で開く。
   * debug ビルドはユーザーが入れた CA を信頼する (下記「アプリ側の設定」)。手元で何かを足す必要は無い。
   * Chrome もユーザーの CA を信頼するので、証明書の警告は出ない。
   * 初回は Chrome の初回起動の画面と、「ローカル ネットワークへのアクセス」の許可 (`ERR_LOCAL_NETWORK_PERMISSION_MISSING`。
     `10.0.2.2` がプライベートアドレスのため) が出る。許可して読み込み直す (`small_phone` では許可は求められなかった)。
   * ログイン → 戻り (OAuth の往復) はこの手順で確認済み。
   * **Android 17 (API 37) の端末では、Quasar にローカルネットワークの権限が要る** (targetSdk 37 のため。`10.0.2.2` は端末と同じ
     サブネット)。ログインを押したときにシステムのダイアログで求めるので、許可する (拒否すると「サーバーに接続できませんでした」。
     10 秒のタイムアウト)。ログインした後なら設定の「実験的機能」→「ローカルネットワークへのアクセス」から。adb で与えるなら
     `adb shell pm grant es.aria_on_the_planet.quasar.debug android.permission.ACCESS_LOCAL_NETWORK`。
     Chrome (Custom Tab) は Chrome 自身の権限で、API 37 のエミュレーターでは求められなかった。

## アプリ側の設定

Android 7 以降、アプリは既定でユーザーが入れた CA を信頼しないので、そのままでは testbed の自前の CA で TLS が通らない。
`app/src/main/res/xml/network_security_config.xml` (manifest の `android:networkSecurityConfig`) の `debug-overrides` で、
**debuggable なビルド (debug) だけ**ユーザーの CA も信頼させている (コミット済み)。release・benchmark (debuggable ではない) は
システムの CA だけなので、benchmark からは testbed に繋げない。

## 確かめ方の例

* **共有から開く** (`Route.OpenLink`): ログインしていない方のサーバのポストの URL を取って共有する。
  ```sh
  url=$(curl -sk --resolve legacy.quasar.test:443:127.0.0.1 \
      "https://legacy.quasar.test/api/v1/timelines/public?local=true&limit=1" | python3 -c 'import json,sys; print(json.load(sys.stdin)[0]["url"])')
  adb shell "am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT '$url' \
      -n es.aria_on_the_planet.quasar.debug/es.aria_on_the_planet.quasar.OpenLink"
  ```
* **通知**: bots が動いていればお気に入り・ブースト・返信・フォローの通知が溜まる。足りなければ `./testbed.sh bots burst 50`。
* **Local のページング**: bots はローカルのポストをあまり作らない (`bots burst 200` でも stable のローカルは 17 件) ので、
  1 ページ (40 件) を超えるには API で投稿を足す (上記「環境を立てる」の `curl`。user2〜5 のトークンで数十件)。
* **ストリーミング**: 自分のブーストは、元のポストがホームの最近の部分にあると Mastodon がストリームで流さないので、
  Home の先頭に新しい項目として出ないことがある (サーバの仕様)。
* **gap・自動更新**: bots の流量 (12 秒ごと) で足りる。速くしたいなら `BOT_INTERVAL` を下げる。

## 版ごとの違い (分かっていること)

* **3.5.19 (legacy)**: `GET /api/v2/notifications` が無い (404)。既定の「Grouped」では通知が出ず、エラーとして 404 の
  HTML がそのまま画面に出る。設定 > Timelines > Grouping を「Individual」(v1) にすると出る。v2 → v1 の自動切り替え・
  バージョン判定はまだ無い。
* **3.5.19**: 引用を知らないので、4.x からの引用ポストは本文の「RE: <リンク>」として届く (サーバ側の仕様)。
* 引用 (bots の quote) は 4.5 以降のサーバだけで行う。
* **Misskey (2026.10.1) のノートには言語が無い**: AP の Note に `contentMap` (言語) を付けないので、どの版の Mastodon でも
  `language` が `null` になる (ノートの作成で `lang` を渡しても同じ)。オンデバイス翻訳は言語の無いポストに出ない。

## つまずいたこと

* nginx で `location` に `proxy_set_header` を書くと `server` レベルのものが消え、`Host` が渡らず全リクエストが 403 に
  なった。ヘッダは各 `location` に書いてある (`proxy/nginx.conf`)。
* Misskey: 新しいサーバは連合しない (`federation: none`) で始まり、`ap/show` 等のレート制限 (1 時間に 30 回等) で
  相互フォローの途中から 429 になった。`bots.py misskey-accounts` が両方を設定する。`users/relation` は配列を返す。
* Postgres の初期化スクリプト (`postgres/`) はデータが空のときしか走らないので、後から足した Misskey の DB は
  `testbed.sh up` (`prepare_misskey_db`) が作る。
* 3.5.19 のイメージは `/opt/mastodon` (4.x は `/mastodon`)。メディアのボリュームは root で作られるので、`up` が
  `chown 991:991` している。
* `init` はホストのユーザーで走らせる (root で作ると `state/` にホスト側から書けない)。
