# Shared signing key

`mosalsalat-shared.jks` (password `mosalsalat`, alias `mosalsalat`) signs every APK
that CI builds so that each new build installs **over** the previous one on your
phone (Android refuses updates signed with a different key).

It is intentionally *not* secret — it only protects updates of this personal,
side-loaded app. If you would rather use a private key, add these repository
secrets and CI will use them instead:

* `SIGNING_KEYSTORE_BASE64` – your keystore, base64 encoded
* `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`

(Switching keys means uninstalling the old app once.)
