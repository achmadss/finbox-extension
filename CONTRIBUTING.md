# Contributing

Adding a bank means writing one class and publishing one APK. The app needs no
change and no release, and this repo is all you need checked out.

Everything here is called an **extension**. It used to be called an extension, and
some names in the app still are — that rename is in progress.

Clone it and build — there is nothing to set up, no account and no token. The
extension API comes from JitPack, which builds it from finbox-android on demand.
The first build of a version JitPack has not seen takes a minute or two while
it does that.

## Add an extension

**1. Create the module.** `extensions/<module>/build.gradle.kts`:

```kotlin
plugins { id("finbox.plugins.extension") }

finbox {
    name = "Bank Jago"
    country = "ID"
    versionCode = 1
}

dependencies {
    implementation(project(":lib"))
}
```

Register it in `settings.gradle.kts`. The module directory name is the
extension's short id: it names the APK, the package and the test resources, so
pick it once and leave it alone. There is no `provider` field — the module name
already said it.

`country` is where the provider operates, ISO 3166-1 alpha-2. Nothing filters on
it yet; it is declared now so that adding the key later would not mean rebuilding
every published extension.

**2. Implement `EmailSource`** in `dev.achmad.finbox.extension.<module>`,
annotated with `@Source`, in a class named after the bank and nothing else:

```kotlin
import dev.achmad.finbox.extension.annotation.Source

@Source
class Jago : EmailSource {

    override val query = EmailQuery.from("noreply@jago.com")

    override suspend fun parse(email: Email): List<ParsedTransaction> { /* ... */ }
}
```

Exactly one `@Source` class per module. Getting that wrong — missing
annotation, two of them, an abstract class, constructor arguments — fails the
build rather than the phone.

The class carries no name, version or id. `:compiler` generates a delegate
called `GeneratedExtension` that the manifest points at, and the app takes the
identity from the manifest instead. An extension's id is derived from its name and
`versionCode`, so both are part of your published contract. That is why the
class name is free to be just `Jago`.

The import matters: the annotation is `dev.achmad.finbox.extension.annotation.Source`
and the interface everything derives from is `dev.achmad.finbox.extension.Source`.
Same name, different packages, the same split Tachiyomi extensions use. You
import the annotation and reach the interface through `EmailSource`, so the two
never both need naming in one file.

**What you implement is what you declare.** `EmailSource` is one of a set of
interfaces the app recognises, and it works out what your extension can read by
asking the class, not by reading a list you wrote. Email is the only one so far.
When a bank publishes receipts some other way, that will be another interface to
implement, and implementing it will be the whole of declaring it.

**3. Add a launcher icon** at `src/main/res/mipmap-<density>/ic_launcher.png`.
The app shows it in the extension list, and `tools/update-repo.py` copies the
192px one into `repo/icon/`.

### The two members

`query` is what the app asks Gmail for. Narrow it to the sender the bank
notifies from, and never put dates in it — the app adds its own window. It only
decides what gets *downloaded*: fetching one message costs twenty quota units
against five for listing five hundred ids, so a whole mailbox is expensive.
`EmailQuery.raw()` takes anything Gmail's search box accepts.

**You must name senders.** There is no way to ask for everything, deliberately:
every enabled extension's query is merged into one search per account, so a
single extension opting out of narrowing spent every other extension's user
their Gmail quota, and nobody could tell which extension did it. If a bank
really does send from unpredictable addresses, name the ones you know and let
`parse()` disown the rest — which is the real safety net, and always was.

`parse()` reads the email, or returns an empty list. Empty is how you disown one,
and it covers both cases the app cares about: mail from another bank, and this
bank's own statements, OTPs and promotions — a bank sends those from
the same address as its receipts. Guard on something a receipt always has and
an advert never does — a reference number, a summary table — and return empty
again if the amount cannot be read. The app then offers the email to the next
extension, so a wrong guess costs nothing but a wasted call.

`amount`, `currency`, `date` and `direction` are required: a transaction missing
any of them is not worth storing, so return nothing instead. The rest are
optional because banks genuinely differ. When the receipt states no time of
its own, pass `email.date`.

**`amount` is in minor units** — cents, sen — always positive. **If you are
writing an Indonesian extension, do nothing about this and do not divide by
100.** ISO 4217 assigns the rupiah two minor digits for a sen that has not
priced anything in decades, so finbox treats IDR as having none: Rp13.000 is
`13000`, which is what `receipt.amount()` already returns. Minor units exist so
that a currency with real cents can be represented at all — SGD 12.50 is `1250`
and has no other honest form.

`direction` is `INCOMING` or `OUTGOING`, and it is the only thing the app itself
knows about how the money moved. Read it from the bank's own wording.

#### Two slots, two different jobs

Beyond the amount and the direction, most receipts state two things, and each
has exactly one home:

| The receipt says | Goes in | For example |
|---|---|---|
| who the other side was | `merchant` | "Nama Merchant", "Penerima", a partner |
| what was typed about *this* one | `description` | "Catatan: kopi" |

`description` is the one that goes wrong. The test is whether two transactions
of the same kind could carry different text there. **Never put the email subject
in it, and never the bank's word for the kind of movement — "QRIS Bayar"
describes the template, not this transaction, and a phrase repeated on every
receipt tells the app nothing.**

That is not a tidiness rule. The app reads `merchant` and `description` as its
evidence that a transaction's purpose is knowable at all, and it deliberately
knows nothing about any bank, so it cannot tell your boilerplate from a real
merchant name. A subject repeated on four hundred receipts arrives looking like
four hundred descriptions, and rows with nothing to go on get categorized by
guesswork instead of being marked unknown.

Leave a field null when the receipt does not state it. A gap is a fact about the
receipt and the app handles it; something invented to fill the gap is not.

### What belongs here, and what doesn't

An extension holds the knowledge of one bank's emails. It never fetches, never
schedules, never touches a token or an HTTP client — the app owns all of that,
and hands over an `Email`.

Conversely the app holds no opinion about parsing. It passes the body exactly as
it arrived, html included; turning markup into readable lines is your call, and
`:lib` does it.

## Use the receipt library

`lib/` is shared by every extension and compiled into each APK. It covers what
banks have in common, and nothing that belongs to one of them:

```kotlin
val receipt = Receipt.of(email)     // flattens html to one line per row

receipt.field("Nomor Referensi", "No. Ref")   // label → value, same line or next
receipt.amount("Nominal")                     // "Rp 1.151.800" → 1151800
receipt.date("Tanggal Transaksi")             // honours a stated WIB/WITA/WIT
receipt.splitDate()                           // a day and a clock on two rows (BNI, Mandiri)
receipt.statedAmount()                        // the first "Rp …" in prose
```

Classifying is not in there, deliberately. Which way the money went comes from
the bank's own wording, so it belongs in your extension as a `when` over that
wording. A shared lookup table would have to know every bank's phrasing, and
would quietly mis-file the first one it didn't.

Two layouts are already handled: label and value on one line (BRI, BNI,
Mandiri) and on two, with or without a colon (Jago). If a new bank breaks something here, fix it
here — that is why it is a library and not copied into each extension.

Anything genuinely shared belongs in `lib/`, never in `extension-api`. The API
is provided by the app, so moving it orphans published extensions; a library
ships inside your APK and costs a release of that extension alone. And "shared"
means shared: one bank's vocabulary in there is one every other extension has to
carry and none of them can correct.

## Test

```bash
./gradlew :extensions:<module>:testDebugUnitTest
```

Note `testDebugUnitTest`, not `test` — in an Android module `test` runs nothing
and still reports success.

## Put it on a device

An extension is an ordinary app, so this is the whole loop:

```bash
./gradlew :extensions:<module>:assembleRelease
adb install -r extensions/<module>/build/outputs/apk/release/<module>-release.apk
```

The app notices as soon as the package lands. No repo, no index, no publish.

**The first time, it will not run.** An extension is handed your email, so
finbox only loads one whose signing certificate you have allowed. A locally
built extension is signed with your own debug key, which nobody has seen before,
so it appears under **Not trusted** in the extension list with its signature
shown. Allow it once and every later build from the same machine loads without
asking — a rebuild keeps the same key. If it goes back to untrusted, something
signed it differently, which is worth knowing about.

Test against real emails. Save one as `src/test/resources/<module>/<case>.txt`,
flattened the way the app hands it over — one line per table row — with names
and account numbers redacted, and assert the parsed amount, date, direction and
merchant. The fixtures are examples of real layouts, not a list of what the
extension supports. `BriTest` and `JagoTest` are worth copying. Cover each distinct layout the bank
sends, and one email that must *not* be claimed.

Plain JUnit on the JVM, no Android. Everything the plugin declares `compileOnly`
is a real `testImplementation` dependency, since tests run without an app to
supply it.

## Publish

```bash
./tools/publish.sh
git add repo && git commit -m "Publish extensions" && git push
```

That runs the tests, builds the release APKs that are missing, and regenerates
`repo/index.json`, which carries each APK's sha256. Always publish through the
script: a rebuilt APK is not byte-identical, so a hand-edited index publishes a
hash the app will reject on install.

Missing is decided by name. The plugin writes
`repo/apk/finbox-<module>-<libVersion>.<versionCode>.apk`, so what gets built
follows from the two things that name it:

- **Bump `versionCode`** in `finbox {}` and that extension alone is rebuilt. Do
  it for every published change, including one that only touches `lib/`, since
  that is compiled into your APK.
- **Bump `libVersion`** in `finbox {}` and that extension is rebuilt against the
  newer API. Only the ones you bump: an extension still on an older supported
  version keeps its published APK.
- **Change neither** and nothing is built. That is the point: an untouched
  version keeps the sha256 the app already knows.

Anything left in `repo/apk/` that no module currently declares is deleted, so a
superseded APK cannot publish the same extension twice.

Or let CI do it — Actions → **Publish** → Run workflow, or `gh workflow run
publish.yml`. It runs the same script and commits `repo/`. Deliberately manual:
publishing is a decision, and a merge to `main` is not one.

The workflow restores the debug keystore from the `DEBUG_KEYSTORE` secret
(`base64 -i ~/.android/debug.keystore | gh secret set DEBUG_KEYSTORE`). Release
APKs are signed with the debug config, and Android refuses an update signed by a
different key than the installed APK, so a runner's own generated key would make
every published extension uninstallable over the old one.

## Versions

**`libVersion` in your `finbox {}` block** is the extension API you build
against. It becomes the APK's `finbox.extension.lib` metadata and the leading
part of its `versionName` (`2.0.7` = API 2.0, versionCode 7).

Each version pins a finbox-android commit in `gradle.properties`:

```properties
finbox.apiRef.2.0=cf0f30cd72
```

JitPack resolves a commit on demand, so a version is a pin rather than a
release and nothing is published twice. The point of pinning per version rather
than sharing one is that an extension built for an older API is not forced to
be rebuilt every time the API grows — yours declares what it needs, and only
that commit is resolved for it.

The app accepts a **list** of exact versions, not a range. A range promises
something about versions nobody checked; the list says which ones were actually
kept working. If your extension stops loading after an app update, its version
left that list, and the fix is to raise `libVersion`, rebuild and republish.

**The API only ever grows.** There is one set of classes at runtime — the app's
— and your `compileOnly` references resolve against them, so an older extension
keeps working exactly as long as nothing it used was removed or changed shape.
That is a discipline, not a guarantee the compiler makes.

Changing the API itself lives in finbox-android. Push it there, then add a pin
for the new version; never move an existing pin, or published extensions
silently rebuild against a different API.

JitPack is the only source: no `mavenLocal()`, on purpose. A jar published on
one machine would build there and nowhere else, and the first person to notice
would be a contributor whose clone does not compile.

The Kotlin version pinned in the root `build.gradle.kts` must match the one
finbox-android builds the API with, or the published metadata is unreadable
here.
