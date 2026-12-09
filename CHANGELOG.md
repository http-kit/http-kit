This project uses [**Break Versioning**](https://www.taoensso.com/break-versioning).

---

# `v2.9.0` (2026-12-09)

- **Dependency**: [on Clojars](https://clojars.org/http-kit/versions/2.9.0)
- **Versioning**: [Break Versioning](https://www.taoensso.com/break-versioning)

http-kit v2.9 is finally here after years of work! 🎉

This is a **major feature, security and maintenance** release. It fixes HTTP request smuggling, response splitting, and gaps in the size limits for WebSocket messages and decompressed client responses. See the [four security advisories affecting v2.8.x](https://github.com/http-kit/http-kit/security/advisories).

Most v2.8.x users should be able to upgrade without code changes but please check [breaking changes](#breaking), especially if you set response framing headers, split duplicate Ring request headers, build WebSocket handshakes, or rely on the type or timing of client response bodies.

As always, please **test carefully and report any unexpected problems**, thank you! 🙏

See linked commits below for details, and big thanks to all contributors!

\- [Peter Taoussanis](https://www.taoensso.com)

## Since `v2.9.0-RC1` (2026-12-03)

* \[fix] \[java] Restore seven v2.8.0 constructor signatures missing from RC1 so existing compiled callers can link \[3cec59c]

## Since `v2.8.0` (2024-04-30)

See linked commits for details!

### BREAKING

* \[mod] \[server] Handler-supplied `Content-Length` and `Transfer-Encoding` are now ignored except for HEAD/304, and malformed request lines are rejected. \[4a37a56]
* \[mod] \[server] \[#615] Handlers that split duplicate Ring request headers on newlines must now split on `,` (on `;` for `Cookie`). \[6475a35]
* \[mod] \[client] \[#366] \[#596] With the default `:as :auto`, HTTP 200 responses for SVG, DOCX, ODT and related media types changed from `String` to `InputStream`. Use `:as :text` for SVG text or `:as :byte-array` for document bytes. (@TheKostins) \[3629757]
* \[mod] \[client] \[#591] \[#593] \[#602] With the default filter, `:as :stream` delivers the body as it arrives, including compressed responses. Read promptly and handle I/O errors during reads (8 MiB unread queue limit). Custom filters still buffer. (@GAumala) \[c96eaea] \[973d386]
* \[mod] \[server] \[GHSA-j9v4-rr7v-r6pw] WebSocket upgrades (including hand-built Ring requests) require an RFC 6455 handshake or return 400. The server also rejects invalid frame sequences and enforces `:max-ws` on incoming messages. (@hibrian827) \[08950e3]
* \[mod] \[server] WebSocket close reasons now reach the peer. Keep private diagnostics in server logs and reasons within 123 UTF-8 bytes. An empty peer Close now reports `1005` (was `1000`) in Ring or `:no-status-received` (was `:normal`) in `:on-close`. \[7876af2]
* \[mod] \[client] Proxy requests with `:tunnel? true` now return an error. Use a forward proxy or establish the tunnel outside http-kit. \[06c821f]
* \[mod] \[server] \[#620] Closing with a WebSocket code in 1016–2999 now throws, and peers sending one receive 1002. Use a private code in 4000–4999 on both ends. (@whilo) \[f773552]
* \[mod] \[java] When recompiling code that calls `HttpRequest.setHeaders` or `HttpUtils.splitAndAddHeader`, catch or declare `org.httpkit.ProtocolException`. \[de33aed] \[7876af2]

### Security

* \[sec] \[server] \[GHSA-qwg7-h8j3-975p] Reject ambiguous HTTP request framing and preserve pipelined response order (@vartija) \[eb60ccf]
* \[sec] \[server] \[GHSA-4gx4-prhm-c233] Reject invalid response headers to prevent response splitting and bound fragmented WebSocket messages. The request line, headers and trailers share a 64 KiB limit (higher if `:max-line` is larger). (@koyokr) \[7876af2]
* \[new] \[server] \[#226] \[#599] Set `:legacy-unsafe-remote-addr? false` to ignore `X-Forwarded-For` when deriving `:remote-addr` (default `true`). See [client IP spoofing behind proxies](https://github.com/http-kit/http-kit/wiki/3-Server#client-ip-address-remote-addr-spoofing) (@Ramblurr) \[72b4a03]
* \[sec] \[client] Strip credentials on cross-origin redirects, verify TLS peers addressed by IP, and prevent unsafe body replays \[f4b60dc]
* \[sec] \[client] Isolate pooled TLS connections by trust policy and handle stalled handshakes \[f922167]
* \[fix] \[client] \[#609] \[#610] Use the default TLS configurer in `make-client`, including HTTPS hostname verification on Java 11+ (@souenzzo) \[ef9172c]
* \[sec] \[client] Reject ambiguous message framing and discard pooled connections with unexpected bytes \[84c5035]
* \[sec] \[client] \[GHSA-h7mc-gw66-cwmx] Apply configured `max-body-filter` limits to both received and decompressed bodies (buffered bodies are unlimited by default) (@EQSTLab) \[af93798]
* \[sec] \[server] \[#619] Bound queued pipelined responses \[b9a0302]
* \[sec] \[server] \[#619] Bound unhandled WebSocket frames \[56a472a]
* \[fix] \[server] Release handled WebSocket frames even while a connection stays busy \[3fdbf68]
* \[sec] \[client] Keep response streaming and decompression off the selector thread and validate connection reuse and retries \[973d386]
* \[sec] \[client] Validate proxy targets and multipart headers, preserve retry offsets, and fix queued request timeouts \[b8f2a35]
* \[sec] \[client] Strip redirect headers independently of locale \[b547df2]
* \[sec] Prevent case conversion from turning invalid header names into valid ones \[3868a5e]
* \[sec] \[server] Stop processing WebSocket frames after close and return true on a successful handshake \[3c6f1bd]
* \[sec] \[server] Validate numeric IPv4 addresses in PROXY protocol headers without DNS lookup \[7046202]
* \[fix] \[server] \[#584] Reject malformed ports in the `Host` header during request parsing (@ianmuge) \[de33aed]

### Other fixes

* \[fix] \[server] Prevent duplicate async responses and honor connection-close after buffered or streaming output \[c4a6ff4]
* \[fix] \[server] Prevent deadlocks when close handlers send to or close a channel \[995aadf]
* \[fix] \[server] Keep unwritten bytes of partial writes \[e113cce]
* \[fix] \[server] Don't end streaming response on empty first send \[349f983]
* \[fix] \[server] Close socket after WebSocket close handshake \[0b747f5]
* \[fix] \[server] \[#578] \[#579] Restore `:on-close` callbacks when clients disconnect from async channels (regression in #375) (@andersmurphy) \[76b869f]
* \[fix] \[server] Keep timers firing after callback failures and fix deadline ordering \[2b122dc]
* \[fix] \[server] \[client] Reduce excess body buffering and close file-mapping streams reliably \[c0f95e9]
* \[fix] \[#601] Avoid integer overflow when growing large body buffers (@reutsharabani) \[e8ade61]
* \[fix] \[server] \[client] \[#581] \[#582] \[#601] Throw instead of trying to allocate impossibly large arrays (@reutsharabani) \[e4937b1]
* \[fix] \[client] \[#607] \[#608] \[#611] Enable SNI with `:insecure? true` (@Ramblurr) (@souenzzo) \[3ba47b8]
* \[fix] \[client] Send all of request with empty body \[824c797]
* \[fix] \[client] \[#574] \[#575] Handle deflate responses both with and without a zlib wrapper (@pieterbreed) \[42ad799]
* \[fix] \[#343] Accept keyword header names \[4f54045]
* \[fix] \[client] \[#580] Fix circular error response after redirect \[76739b0]
* \[fix] \[server] \[client] Validate HTTP statuses and WebSocket control frame sizes, parse charset parameters, and standardize HTTP dates \[3283c05]
* \[fix] \[client] \[#418] Allow response header lines over 16 KiB within a fixed 64 KiB total for the status line, headers and trailers \[973e263]
* \[fix] \[client] \[#583] \[#594] Don't send Content-Length: 0 if body is nil (@GAumala) \[eefe7c1]
* \[fix] \[client] \[#592] Fix number encoding in `MultipartEntity` (@GAumala) \[2baeab5]
* \[fix] \[server] \[#196] Return 431 for oversized header line \[26a0155]
* \[fix] \[server] Return 400 for oversized chunk line \[4cd3fe1]
* \[fix] \[server] \[#606] \[#585] Return 400 for protocol exceptions (@caioguedes) \[772737f]
* \[fix] \[server] Set stopped status before stop callback \[0e61345]
* \[fix] \[server] `server-status`: ignore JVM locale \[4a95cc8]
* \[fix] \[server] Avoid reflection when starting a server under GraalVM \[651a20d]

### Performance

* \[fix] \[#496] \[#573] Cap bytes per socket write to limit native memory use with large bodies \[ae2085a]
* \[fix] \[client] \[#568] \[#569] Fix a connection-pool performance regression affecting requests to many hosts (also in v2.8.1) (@bsless) \[3831982]
* \[prf] \[client] Reuse explicitly persistent HTTP/1.0 connections when response framing permits \[410ec78]

### New

* \[new] \[server] \[#619] Add `queued-bytes` to see how much outgoing data a channel has waiting for a slow client (@whilo) \[d8f28ef]
* \[new] \[server] \[#588] \[#589] Add `server-join` to wait for a server to stop (also in v2.8.1) (@hlship) \[b31d588]
* \[new] \[server] \[#454] \[#600] Set `:legacy-content-length? false` to supply a HEAD response length without generating the body (@Ramblurr) \[e33f7c9]
* \[new] \[client] \[server] \[#618] Add support for HTTP QUERY method (@Ramblurr) \[7f8c701]
* \[new] \[server] \[#613] Add `:protocol` to Ring requests to match Ring spec (@souenzzo) \[43f3bf1]
* \[new] \[client] \[#517] \[#567] Expose Java request and response methods for instrumentation (@jefimm) \[082eb7f]

### Docs

* \[doc] \[#597] Note virtual thread stalls on JVM 21-23 \[9a7dee4]
* \[doc] Expand guidance on production reverse proxies and client IP spoofing, and link from the README \[fd6b993] \[016e771]
* \[doc] \[#612] \[#571] Document multipart requests and streaming responses, and fix the server migration link \[c9eb65e]
* \[doc] \[#570] \[#572] Add updated WebSocket example to wiki (@jf) \[a0d39bf]
* \[doc] Mention `utils/new-worker` util \[1d173fe]

### Build and tests, etc.

* \[nop] Update provided Clojure to 1.12.8 and add an opt-in 1.13.0-alpha11 profile \[1e558f2]
* \[new] \[ci] \[#614] Update CI actions and test coverage (JDK 17/21/25, GraalVM 21/25) (@souenzzo) \[7bd0a06] \[eebf6d1] \[5c6cf6e]
* \[fix] \[server] \[client] Make native-image tests check the current build and report assertion failures \[944f97e]
* \[tst] \[client] Use local servers for TLS checks in CI and avoid test server port collisions \[911bf97] \[7ff5d01]
* \[fix] \[client] \[#590] \[#576] Fix warning during client tests (@kolstae) \[a8a5df8]

---

# `v2.9.0-RC1` (2026-12-03)

- **Dependency**: [on Clojars](https://clojars.org/http-kit/versions/2.9.0-RC1)
- **Versioning**: [Break Versioning](https://www.taoensso.com/break-versioning)

This is a significant **security and maintenance** pre-release. It's expected to be stable, but the changes affect core networking paths: please **test carefully and report any unexpected problems**, thank you! 🙏

No significant changes since v2.9.0-beta5.

See linked commits below for details, and big thanks to all contributors!

\- [Peter Taoussanis](https://www.taoensso.com)

## Since `v2.9.0-beta4` (2026-07-31)

### BREAKING

* \[mod] \[server] \[#615] Normalize duplicate headers \[6475a35]
  - Duplicate request headers in Ring request maps are now joined with `,` (`;` for `Cookie`) instead of newlines. Handlers that split these on newlines should split on the new delimiters instead.
* \[mod] \[server] \[#620] Reject unassigned WebSocket close codes (@whilo) \[f773552]
  - Closing a channel with a code in 1016-2999 now throws, and a peer that starts a close with one receives 1002 instead of an echo. Both endpoints should use a code in 4000-4999 instead.

### Fixes

* \[sec] \[server] \[#619] Bound queued pipelined responses \[b9a0302]
* \[sec] \[server] \[#619] Bound unhandled WebSocket frames \[56a472a]
* \[sec] \[client] Strip redirect headers independently of locale \[b547df2]
* \[sec] Don't convert invalid header names to valid \[3868a5e]
* \[fix] \[#496] \[#573] Cap bytes per socket write \[ae2085a]
* \[fix] \[server] Don't end streaming response on empty first send \[349f983]
* \[fix] \[server] Close socket after WebSocket close handshake \[0b747f5]
* \[fix] \[server] Don't retain handled WebSocket frames \[3fdbf68]
* \[fix] \[server] Don't close connections under write lock \[995aadf]
* \[fix] \[server] Keep unwritten bytes of partial writes \[e113cce]
* \[fix] \[client] \[#580] Fix circular error response after redirect \[76739b0]
* \[fix] \[client] Send all of request with empty body \[824c797]
* \[fix] \[#343] Accept keyword header names \[4f54045]
* \[fix] \[client] \[#418] Allow response header lines up to 64KB \[973e263]
* \[fix] \[server] \[#196] Return 431 for oversized header line \[26a0155]
* \[fix] \[server] Return 400 for oversized chunk line \[4cd3fe1]
* \[fix] \[server] Set stopped status before stop callback \[0e61345]
* \[fix] \[server] `server-status`: ignore JVM locale \[4a95cc8]

### New

* \[new] \[server] \[#619] Add `queued-bytes` (@whilo) \[d8f28ef]
* \[new] \[client] \[server] \[#618] Add support for HTTP QUERY method (@Ramblurr) \[7f8c701]
* \[doc] \[#597] Note virtual thread stalls on JVM 21-23 \[9a7dee4]
* \[doc] \[#612] \[#571] Correct client and server docstrings \[c9eb65e]

---

# `v2.9.0-beta5` (2026-11-22)

- **Dependency**: [on Clojars](https://clojars.org/http-kit/versions/2.9.0-beta5)
- **Versioning**: [Break Versioning](https://www.taoensso.com/break-versioning)

This is a significant **security and maintenance** pre-release. It's expected to be stable, but the changes affect core networking paths: please **test carefully and report any unexpected problems**, thank you! 🙏

See linked commits below for details, and big thanks to all contributors!

\- [Peter Taoussanis](https://www.taoensso.com)

## Since `v2.9.0-beta4` (2026-07-31)

### BREAKING

* \[mod] \[server] \[#615] Normalize duplicate headers \[6475a35]
  - Duplicate request headers in Ring request maps are now joined with `,` (`;` for `Cookie`) instead of newlines. Handlers that split these on newlines should split on the new delimiters instead.
* \[mod] \[server] \[#620] Reject unassigned WebSocket close codes (@whilo) \[f773552]
  - Closing a channel with a code in 1016-2999 now throws, and a peer that starts a close with one receives 1002 instead of an echo. Both endpoints should use a code in 4000-4999 instead.

### Fixes

* \[sec] \[server] \[#619] Bound queued pipelined responses \[b9a0302]
* \[sec] \[server] \[#619] Bound unhandled WebSocket frames \[56a472a]
* \[sec] \[client] Strip redirect headers independently of locale \[b547df2]
* \[sec] Don't convert invalid header names to valid \[3868a5e]
* \[fix] \[#496] \[#573] Cap bytes per socket write \[ae2085a]
* \[fix] \[server] Don't end streaming response on empty first send \[349f983]
* \[fix] \[server] Close socket after WebSocket close handshake \[0b747f5]
* \[fix] \[server] Don't retain handled WebSocket frames \[3fdbf68]
* \[fix] \[server] Don't close connections under write lock \[995aadf]
* \[fix] \[server] Keep unwritten bytes of partial writes \[e113cce]
* \[fix] \[client] \[#580] Fix circular error response after redirect \[76739b0]
* \[fix] \[client] Send all of request with empty body \[824c797]
* \[fix] \[#343] Accept keyword header names \[4f54045]
* \[fix] \[client] \[#418] Allow response header lines up to 64KB \[973e263]
* \[fix] \[server] \[#196] Return 431 for oversized header line \[26a0155]
* \[fix] \[server] Return 400 for oversized chunk line \[4cd3fe1]
* \[fix] \[server] Set stopped status before stop callback \[0e61345]
* \[fix] \[server] `server-status`: ignore JVM locale \[4a95cc8]

### New

* \[new] \[server] \[#619] Add `queued-bytes` (@whilo) \[d8f28ef]
* \[new] \[client] \[server] \[#618] Add support for HTTP QUERY method (@Ramblurr) \[7f8c701]
* \[doc] \[#597] Note virtual thread stalls on JVM 21-23 \[9a7dee4]
* \[doc] \[#612] \[#571] Correct client and server docstrings \[c9eb65e]

---

# `v2.9.0-beta4` (2026-07-31)

- **Dependency**: [on Clojars](https://clojars.org/http-kit/versions/2.9.0-beta4)
- **Versioning**: [Break Versioning](https://www.taoensso.com/break-versioning)

This is a **security and maintenance** pre-release with extensive protocol hardening across the server, client, and WebSocket implementations. It's expected to be stable, but the changes affect core networking paths: please **test carefully and report any unexpected problems**, thank you! 🙏

See linked commits below for details, and big thanks to all contributors!

\- [Peter Taoussanis](https://www.taoensso.com)

## Security and compatibility note ⚠️

This release rejects several malformed or ambiguous HTTP and WebSocket forms
that were previously accepted, and fixes request, response, TLS, redirect,
pooling, and resource-limit hazards.

Configured `max-body-filter` limits now apply to both received and
automatically decompressed response sizes. Buffered responses remain unlimited
by default; use `max-body-filter` or `:as :stream` for untrusted content.

Three uncommon behaviours intentionally change: malformed WebSocket handshakes
are rejected, the server now owns wire response framing, and unsupported
`:tunnel? true` proxy requests fail explicitly. Please see the BREAKING entries
for affected users and remediation.

## Since `v2.9.0-beta3` (2025-11-04)

### BREAKING

* \[mod] \[server] Harden HTTP boundaries \[4a37a56]
* \[mod] \[server] \[GHSA-j9v4-rr7v-r6pw] WebSocket enforce protocol state (@hibrian827) \[08950e3]
* \[mod] \[client] Proxy reject broken tunnels \[06c821f]

### Fixes

* \[sec] \[server] \[GHSA-qwg7-h8j3-975p] Preserve protocol integrity (@vartija) \[eb60ccf]
* \[sec] \[server] \[GHSA-4gx4-prhm-c233] Enforce protocol boundaries (@koyokr) \[7876af2]
* \[sec] \[client] Preserve protocol integrity \[973d386]
* \[sec] \[client] Preserve request integrity \[f4b60dc]
* \[sec] \[client] Enforce message integrity \[84c5035]
* \[sec] \[client] \[GHSA-h7mc-gw66-cwmx] Enforce decoded max-body limits (@EQSTLab) \[af93798]
* \[sec] \[client] Harden request handling \[b8f2a35]
* \[sec] \[client] Isolate TLS policies \[f922167]
* \[sec] \[server] WebSocket preserve close semantics \[3c6f1bd]
* \[sec] \[server] Proxy validate numeric addresses \[7046202]
* \[fix] \[server] Preserve response lifecycle \[c4a6ff4]
* \[fix] \[server] \[client] Protocol normalize public contracts \[3283c05]
* \[fix] \[server] \[client] Bodies reduce resource hazards \[c0f95e9]
* \[fix] \[client] \[#609] \[#610] `make-client` to use default SSL configurer if available (@souenzzo) \[ef9172c]
* \[fix] \[client] \[#607] \[#608] \[#611] Enable SNI with `:insecure? true` (@Ramblurr) (@souenzzo) \[3ba47b8]
* \[prf] \[client] Reuse HTTP/1.0 connections \[410ec78]
* \[fix] \[server] Timer preserve scheduler liveness \[2b122dc]
* \[fix] \[server] \[client] Graal validate current builds \[944f97e]

### New

* \[new] \[client] \[#591] \[#593] \[#602] Make RespListener immediately stream response (@GAumala) \[c96eaea]
* \[new] \[server] \[#606] \[#585] Return 400 for protocol exceptions (@caioguedes) \[772737f]
* \[new] \[server] \[#613] Add `:protocol` to Ring requests to match Ring spec (@souenzzo) \[43f3bf1]

---

# `v2.9.0-beta3` (2025-11-04)

- **Dependency**: [on Clojars](https://clojars.org/http-kit/versions/2.9.0-beta3)
- **Versioning**: [Break Versioning](https://www.taoensso.com/break-versioning)

This is a **feature and maintenance** pre-release. It's expected to be stable but as always, please **test carefully and report any unexpected problems**, thank you! 🙏

See linked commits below for details, and big thanks to all contributors!

\- [Peter Taoussanis](https://www.taoensso.com)

## Security note ⚠️

This release includes a new `:legacy-unsafe-remote-addr?` option for http-kit server kindly provided by @Ramblurr. The default value (`true`) retains the old (unsafe) behaviour for backwards compatibility, but you may want to check the [relevant docs](https://github.com/http-kit/http-kit/wiki/3-Server#client-ip-address-remote-addr-spoofing) and consider a change for improved security.

## Since `v2.9.0-beta2` (2025-08-19)

* [REVERTED](https://github.com/http-kit/http-kit/pull/593#issuecomment-3485787486) \[new] \[client] \[#591] \[#593] Make RespListener immediately stream response (@GAumala) \[fc1254c]
* \[fix] \[#601] Avoid int overflow in DynamicBytes (@reutsharabani) \[e8ade61]

## Since `v2.8.0` (2024-04-30)

* \[fix] \[server] \[#584] Reject invalid host header ports (@ianmuge) \[de33aed]
* \[fix] \[server] \[#578] [#579] Fix regression in #375 (@andersmurphy) \[76b869f]
* \[fix] \[client] [#592] Fix number encoding in `MultipartEntity` (@GAumala) \[2baeab5]
* \[fix] \[client] \[#574] [#575] Fix possible `java.util.zip.ZipException` for deflate encodings (@pieterbreed) \[42ad799]
* \[fix] \[client] \[#568] [#569] Fix performance regression (@bsless) \[3831982]
* \[fix] \[client] \[#583] [#594] Don't send Content-Length: 0 if body is nil (@GAumala) \[eefe7c1]
* \[fix] \[client] \[#590] [#576] Fix warning during client tests (@kolstae) \[a8a5df8]
* \[new] \[server] \[#454] \[#600] Add `:legacy-content-length?` option (@Ramblurr) \[e33f7c9]
* \[new] \[server] \[#226] \[#599] Add `:legacy-unsafe-remote-addr?` option for secure IP handling (@Ramblurr) \[72b4a03]
* \[new] \[server] \[#588] \[#589] Add `server-join` function (@hlship) \[b31d588]
* \[new] \[server] \[client] \[#581] \[#582] \[#601] Throw instead of trying to allocate impossibly large arrays (@reutsharabani) \[e4937b1]
* \[new] \[client] \[#517] \[#567] Add some Java methods to better enable instrumentation (@jefimm) \[082eb7f]
* \[new] \[client] \[#366] [#596] Check for non-text doc types with "text" or "xml" in Content-Type (@TheKostins) \[3629757]
* \[doc] Mention `utils/new-worker` util \[1d173fe]
* \[doc] Extend production info section, link directly from README \[fd6b993]
* \[doc] \[#570] [#572] Add updated WebSocket example to wiki (@jf) \[a0d39bf]

---

# `v2.9.0-beta2` (2025-08-19)

- **Dependency**: [on Clojars](https://clojars.org/http-kit/versions/2.9.0-beta2)
- **Versioning**: [Break Versioning](https://www.taoensso.com/break-versioning)

This is a **feature and maintenance** pre-release. It's expected to be stable but as always, please **test carefully and report any unexpected problems**, thank you! 🙏

See linked commits below for details, and big thanks to all contributors!

\- [Peter Taoussanis](https://www.taoensso.com)

## Security note ⚠️

This release includes a new `:legacy-unsafe-remote-addr?` option for http-kit server kindly provided by @Ramblurr. The default value (`true`) retains the old (unsafe) behaviour for backwards compatibility, but you may want to check the [relevant docs](https://github.com/http-kit/http-kit/wiki/3-Server#client-ip-address--remote-addr-spoofing) and consider a change for improved security.

## Since `v2.9.0-beta1` (2025-04-15)

- \[fix] \[client] [#583] [#594] Don't send Content-Length: 0 if body is nil (@GAumala) \[eefe7c1]
- \[new] \[client] [#591] [#593] Make RespListener immediately stream response (@GAumala) \[cdb06f2]
- \[new] \[client] [#366] [#596] Check for non-text doc types with "text" or "xml" in Content-Type (@TheKostins) \[3629757]
- \[new] \[server] \[client] [#581] [#582] Throw instead of trying to allocate impossibly large arrays (@reutsharabani) \[e4937b1]
- \[new] \[server] [#454] [#600] Add `:legacy-content-length?` option (@Ramblurr) \[e33f7c9]
- \[new] \[server] [#226] [#599] Add `:legacy-unsafe-remote-addr?` option for secure IP handling (@Ramblurr) \[72b4a03]

---

# `v2.8.1` (2025-08-19)

- **Dependency**: [on Clojars](https://clojars.org/http-kit/versions/2.8.1)
- **Versioning**: [Break Versioning](https://www.taoensso.com/break-versioning)

This is a **stable hotfix release** to backport 2 commits from the v2.9 dev branch:

- \[new] \[server] [#588] [#589] Add `server-join` function (@hlship) \[a251a4c]
- \[fix] \[client] [#568] [#569] Fix performance regression (@bsless) \[a879b3d]

This should be a safe update for users of v2.8.0.

---

# `v2.9.0-beta1` (2025-04-15)

- **Dependency**: [on Clojars](https://clojars.org/http-kit/versions/2.9.0-beta1)
- **Versioning**: [Break Versioning](https://www.taoensso.com/break-versioning)

This is a **feature and maintenance** pre-release. It's expected to be stable but as always, please **test carefully and report any unexpected problems**, thank you! 🙏

See linked commits below for details, and big thanks to all contributors!

\- [Peter Taoussanis](https://www.taoensso.com)

## Since `v2.8.0` (2024-04-30)

* \[fix] [server] [#584] Reject invalid host header ports (@ianmuge) \[de33aed]
* \[fix] [server] [#578] [#579] Fix regression in #375 (@andersmurphy) \[76b869f]
* \[fix] [client] [#592] Fix number encoding in `MultipartEntity` (@GAumala) \[2baeab5]
* \[fix] [client] [#590] [#576] Fix warning during client tests (@kolstae) \[a8a5df8]
* \[fix] [client] [#574] [#575] Fix possible `java.util.zip.ZipException` for deflate encodings (@pieterbreed) \[42ad799]
* \[fix] [client] [#568] [#569] Fix performance regression (@bsless) \[3831982]
* \[new] [server] [#588] [#589] Add `server-join` function (@hlship) \[b31d588]
* \[new] [client] [#517] [#567] Add some Java methods to better enable instrumentation (@jefimm) \[082eb7f]
* \[doc] Mention `utils/new-worker` util \[1d173fe]
* \[doc] Extend production info section, link directly from README \[fd6b993]
* \[doc] [#570] [#572] Add updated WebSocket example to wiki (@jf) \[a0d39bf]

---

# `v2.8.0` (2024-04-30)

> **Dep/s**: http-kit is [on Clojars](https://clojars.org/http-kit/versions/2.8.0).  
> **Versioning**: http-kit uses [Break Versioning](https://www.taoensso.com/break-versioning).

This is a **major feature and maintenance** release. As always, please **test carefully and report any unexpected problems**, thank you! 🙏

Highlights include:

- Support for the latest Ring async and WebSocket APIs
- Performance improvements, incl. auto use of JVM 21+ virtual threads when available
- Numerous minor features, fixes, and other improvements

Please see linked commits below for details.

A huge thanks to the 10 contributors who helped create this release!

\- [Peter Taoussanis](https://www.taoensso.com)

## Changes since `v2.7.0` (2023-06-30)

* 6db3f0f [mod] Bump minimum Java version: 7->8
* If using **AOT/uberjar**, please ensure that you build with the **lowest Java version** that you'd like to support.

## Fixes since `v2.7.0` (2023-06-30)

* 2474302 [fix] [client] [#535] [#536] Fix handling of some bad ssl certificates (@jeffdik)
* b9f84d5 [fix] [client] [#523] Basic support for trailer section in chunked encoding responses
* b45725f [fix] [server] [#543] Migrate away from `SimpleDateFormat` to `java.time`, fixes native-image issue (@borkdude)
* 45a4b53 [fix] [server] [#537] Respond with `Connection: Close` when appropriate
* 126d5df [fix] [client] [#528] Possible fix for broken `insecure?` client option
* 9be19c0 [fix] [client] [#528] Re-enable insecure SSL client tests disabled for #513
* de3596a [fix] [server] [#539] [#540] Prevent race condition in `TimerService` (@weavejester)
* 99de95b [fix] [server] [#552] [#553] Bad arg order causing broken loggers config (@frwdrik)
* 2dcfa29 [fix] [server] [#546] Fix Jetty server SNI check in client tests (@weavejester)
* ed6833e [fix] [client] [#560] Attempted fix to allow SSL with IP host
* 48cb7fe [fix] [server] [#559] Add missing `Content-Type` header to last-resort error responses
* bfba515 [fix] [client] Ignore nil clients, even when they're delay-wrapped
* 8738140 [fix] [server] [#551] Unintentional code duplication (@slipset)
* 491e19c [fix] [tests] Flaky timing in CI
* e2ca731 [fix] Resolve Lein composite profile warning

## New since `v2.7.0` (2023-06-30)

* c91a752 [new] [server] [#546] Add support for Ring WebSocket API (@weavejester)
* 6652df8 [new] [server] [#394] [#538] Add support for Ring async handler arities (@weavejester)
* 47129af [new] [server] Refactor worker threading, use virtual threads by default on JVM 21+
* e38169b [new] [client] Refactor worker threading, use virtual threads by default on JVM 21+
* 741eed8 [new] [tests] Add new benchmark suite
* 2a74dbf [new] [tests] Add first benchmark results
* af5550f [new] [client] [#554] Support non-ASCII characters on multipart filenames (@davartens)
* 41940f3 [new] [client] [server] Add public worker constructors
* f267426 [new] [client] [server] `utils/new-worker` improvements
* 890de2d [new] [client] [#561] [#562] Add `:nested-param-style` option to client requests (@wevre)

## Other improvements since `v2.7.0` (2023-06-30)

* 5379f62 [new] [server] [#546] Also test without support for Ring WebSocket API
* 4813a17 [nop] [#530] [#531] Update dep: `http.async.client` (@NoahTheDuke)
* 9877bca [nop] [client] Don't submit tasks to closed pool
* 92fc3fe [wiki] Add client page from legacy website (@harold)
* 9b131e2 [wiki] Clean-up, update client docs
* Updated dependencies

## Everything since `v2.8.0-RC1` (2024-02-06)

* 890de2d [new] [client] [#561] [#562] Add `:nested-param-style` option to client requests (@wevre)

---

# `v2.8.0-RC1` (2024-02-26)

> 📦 [Available on Clojars](https://clojars.org/http-kit/versions/2.8.0-RC1), this project uses [Break Versioning](https://www.taoensso.com/break-versioning).

This is a **major feature and maintenance** pre-release.  
Please **test carefully and report any unexpected problems**, thank you! 🙏

Highlights include:

- Support for the latest Ring async and WebSocket APIs
- Performance improvements, incl. auto use of JVM 21+ virtual threads when available
- Numerous minor features, fixes, and other improvements

Please see linked commits below for details.

A huge thanks to all contributors!

## Changes since `v2.7.x`

* 6db3f0f [mod] Bump minimum Java version: 7->8
* If using **AOT/uberjar**, please ensure that you build with the **lowest Java version** that you'd like to support.

## Fixes since `v2.7.x`

* 2474302 [fix] [client] [#535] [#536] Fix handling of some bad ssl certificates (@jeffdik)
* b9f84d5 [fix] [client] [#523] Basic support for trailer section in chunked encoding responses
* b45725f [fix] [server] [#543] Migrate away from `SimpleDateFormat` to `java.time`, fixes native-image issue (@borkdude)
* 45a4b53 [fix] [server] [#537] Respond with `Connection: Close` when appropriate
* 126d5df [fix] [client] [#528] Possible fix for broken `insecure?` client option
* 9be19c0 [fix] [client] [#528] Re-enable insecure SSL client tests disabled for #513
* de3596a [fix] [server] [#539] [#540] Prevent race condition in `TimerService` (@weavejester)
* 99de95b [fix] [server] [#552] [#553] Bad arg order causing broken loggers config (@frwdrik)
* 2dcfa29 [fix] [server] [#546] Fix Jetty server SNI check in client tests (@weavejester)
* ed6833e [fix] [client] [#560] Attempted fix to allow SSL with IP host
* 48cb7fe [fix] [server] [#559] Add missing `Content-Type` header to last-resort error responses
* bfba515 [fix] [client] Ignore nil clients, even when they're delay-wrapped
* 8738140 [fix] [server] [#551] Unintentional code duplication (@slipset)
* 491e19c [fix] [tests] Flaky timing in CI
* e2ca731 [fix] Resolve Lein composite profile warning

## New since `v2.7.x`

* c91a752 [new] [server] [#546] Add support for Ring WebSocket API (@weavejester)
* 6652df8 [new] [server] [#394] [#538] Add support for Ring async handler arities (@weavejester)
* 47129af [new] [server] Refactor worker threading, use virtual threads by default on JVM 21+
* e38169b [new] [client] Refactor worker threading, use virtual threads by default on JVM 21+
* 741eed8 [new] [tests] Add new benchmark suite
* 2a74dbf [new] [tests] Add first benchmark results
* af5550f [new] [client] [#554] Support non-ASCII characters on multipart filenames (@davartens)
* 41940f3 [new] [client] [server] Add public worker constructors
* f267426 [new] [client] [server] `utils/new-worker` improvements

## Other improvements since `v2.7.x`

* 5379f62 [new] [server] [#546] Also test without support for Ring WebSocket API
* 4813a17 [nop] [#530] [#531] Update dep: `http.async.client` (@NoahTheDuke)
* 9877bca [nop] [client] Don't submit tasks to closed pool
* 92fc3fe [wiki] Add client page from legacy website (@harold)
* 9b131e2 [wiki] Clean-up, update client docs
* Updated dependencies

---

# `v2.8.0-beta3` (2023-10-11)

> 📦 [Available on Clojars](https://clojars.org/http-kit/versions/2.8.0-beta3), this project uses [Break Versioning](https://www.taoensso.com/break-versioning).

**Hotfix**: identical to `v2.8.0-beta2` but removes an unintended dependency on Cider. Thanks to @borkdude for the report!

# `v2.8.0-beta2` (2023-10-11)

> 📦 [Available on Clojars](https://clojars.org/http-kit/versions/2.8.0-beta2), this project uses [Break Versioning](https://www.taoensso.com/break-versioning).

This is an early **maintenance and feature pre-release**.  
Please **test carefully and report any unexpected problems**, thank you! 🙏

## Fixes since `v2.8.0-beta1`

* de3596a [fix] [server] [#539] [#540] Prevent race condition in TimerService (@weavejester)
* 2474302 [fix] [client] [#535] [#536] Fix handling of some bad ssl certificates (@jeffdik)
* b45725f [fix] [server] [#543] Migrate away from SimpleDateFormat to java.time, fixes native-image issue (@borkdude)
* 45a4b53 [fix] [server] [#537] Respond with `Connection: Close` when appropriate

## New since `v2.8.0-beta1`

* 741eed8 [new] [tests] Add new benchmark suite
* 2a74dbf [new] [tests] Add first benchmark results
* 6652df8 [new] [server] [#394] [#538] Add support for Ring async handler arities (@weavejester)
* 41940f3 [new] [client] [server] Add public worker constructors
* f267426 [new] `utils/new-worker` improvements

## Other improvements since `v2.8.0-beta1`

* 7d49819 [nop] Bump Jetty dependency, fix broken tests
* 9877bca [nop] [client] Don't submit tasks to closed pool
* 92fc3fe [wiki] Add client page from legacy website (@harold)
* 9b131e2 [wiki] Clean-up, update client docs

---

# `v2.8.0-beta1` (2023-09-27)

> 📦 [Available on Clojars](https://clojars.org/http-kit/versions/2.8.0-beta1), this project uses [Break Versioning](https://www.taoensso.com/break-versioning).

This is an early **maintenance and feature pre-release**.  
Please **test carefully and report any unexpected problems**, thank you! 🙏

The main improvement in this release is to make it easier to automatically get good performance from http-kit client + server. Virtual threads are now used by default for both client and server on Java 21+, otherwise the default worker pools are now automatically sized based on available processor count.

As before, you may still want to [customize](https://github.com/http-kit/http-kit/wiki/3-Server#custom-request-queues) your request queue and/or worker threading - but the changes here make it much easier to get started with reasonable defaults.

As always, feedback welcome! Cheers :-)

\- Peter Taoussanis

## Changes since `v2.7.x`

* 6db3f0f [mod] Bump minimum Java version: 7->8

## Fixes since `v2.7.x`

* b9f84d5 [fix] [client] [#523] Basic support for trailer section in chunked encoding responses
* 126d5df [fix] [client] [#528] Possible fix for broken `insecure?` client option
* 9be19c0 [fix] [client] [#528] Re-enable insecure SSL client tests disabled for #513

## New since `v2.7.x`

* 47129af [new] [server] Refactor worker threading, use virtual threads by default on JVM 21+
* e38169b [new] [client] Refactor worker threading, use virtual threads by default on JVM 21+

## Other improvements since `v2.7.x`

* 4813a17 [nop] [#530] [#531] Update dep: `http.async.client` (@NoahTheDuke)

---

# `v2.7.0` (2023-06-30)

> 📦 [Available on Clojars](https://clojars.org/http-kit/versions/2.7.0)

Please **test carefully** and **report any issues**!

Identical to `v2.7.0-RC1` except for:

* cdfc5fb [fix] [client] [#524] Reliably close InputStream when data too large (@rublag)

## Changes since `v2.6.0` ⚠️

* [BREAK] [#528] [Client] Support for `:insecure?` flag is currently broken
* 6158351 [mod] [Client] [#501] [#502] Join multiple headers with "\n" rather than "," (@g23)

---

# `v2.7.0-RC1` (2023-05-30)

> 📦 [Available on Clojars](https://clojars.org/http-kit/versions/2.7.0-RC1)

Identical to `v2.7.0-beta3`.

---

# `v2.7.0-beta3` (2023-05-03)

> 📦 [Available on Clojars](https://clojars.org/http-kit/versions/2.7.0-beta3)

Identical to `v2.7.0-beta2` except for:

* 10501a5 [fix] [#520] Remove unintended dependency on `cider-nrepl` plugin (@harold)

---

# `v2.7.0-beta2` (2023-04-24)

> 📦 [Available on Clojars](https://clojars.org/http-kit/versions/2.7.0-beta2)

This is a **major pre-release** that includes many significant fixes and new features.  
Please test carefully and **report any issues**!

A big thanks to the many contributors 🙏

## Changes since `v2.6.0` ⚠️

* [BREAK] [#528] [Client] Support for `:insecure?` flag is currently broken
* 6158351 [mod] [Client] [#501] [#502] Join multiple headers with "\n" rather than "," (@g23)

## New since `v2.6.0`

* ed1cb8e [nop] [Docs] Introduced a new [community docs wiki](https://github.com/http-kit/http-kit/wiki)
* e5c8caa [new] [Client] [#393 #513] Use SNI client by default for Java >= 8
* 02a3739 [new] [Server] [Client] [#510] [#461] Support custom address & channel providers, enable Unix Domain Sockets (@kipz)
* 17eacca [new] [Client] Support dereffable `:client` vals
* 7cba2db [new] [Server] [#504] Add temporary clj-kondo support for `with-channel` (@figurantpp)
* eafdfcd [#224 #451] [Client] [New] Add basic multipart/mixed support (@vtrbtf)
* 4dd4ee5 [#400 #490] [Client] [New] Add `:as :raw-byte-array` coercion for babashka use case (@xfthhxk)
* 13e38b8 [#485] [Client] [New] Add HTTP LIST method (@greglook)
* 727b4f1 [#484] [Server] [New] Add `:start-time` initial timestamp to requests (@niquola)
* 754fe88 [#479] [Server] [New] Add `org.http-kit.memmap-file-threshold` JVM property (@ikappaki)

## Fixes since `v2.6.0`

* 304c042 [fix] [Client] [#464] Retain dynamic client on client redirects
* 4ff7dba [fix] [Server] [#498] [#499] Don't send Content-Length header for status 1xx or 204 (@restenb)
* d6fa328 [fix] [Server] [#375] [EXPERIMENTAL] NB prevent unintentional re-use of channels (@osbert)
* 2feb510 [fix] [Client] [#446] [EXPERIMENTAL] Use host as key for keepalive conns (@luizhespanha)
* 48a4688 [fix] [Server] [#504] [#508] Add missing ^:deprecated meta for `with-channel`, et al.
* 5b742ed [fix] [Client] [#503] Properly close sockets when calling stop() on client (@benbramley)
* 7632f46 [fix] [Client] [#505] Prevent duplicate headers in HeaderMap, fix broken tests (@kipz)
* 550da73 [#493 #491] [Server] [fix] Send '100 Continue' response only once (@zgtm)

## Other improvements since `v2.6.0`

* c393759 [nop] [Tests] [#508] [#512] Move all tests from `with-channel` to `as-channel` (@kipz)
* e2d7103 [new] [Build] [#509] [#511] Add native-image test to CI (@borkdude)
* dff3bab [new] [Build] [#507] Add GitHub to build and run tests (@kipz)
* cf13651 [#495] [Server] [Docs] Improve error message of HTTP server loop error (@tweeks-reify)
* 88e5a04 [Housekeeping] [Server] Use const for Content-Length header
* deac8ee [Client] [Docs] Improve `client/request` docstring
* 9b04909 Update some dependencies

---

# v2.6.0 (2022-06-13)

```clojure
[http-kit "2.6.0"]
```

> Non-breaking maintenance release with some fixes and minor features
> See [here](https://github.com/taoensso/encore#recommended-steps-after-any-significant-dependency-update) recommended steps when updating any Clojure/Script dependencies.

Identical to `v2.6.0-RC1`.

## Changes since `v2.5.3`

* [#476] [Server] Optimization: change buildRequestMap to create a PersistentHashMap directly (@bsless)

## New since `v2.5.3`

* [#471 #472] [Client] Add option to not automatically add Accept-Content header (@MarcoNicolodi)

## Fixes since `v2.5.3`

* [#469 #489] [Client] Properly unrecycle req when kept-alive conn wasn't able to be reused (@xwang1498)
* [#475 #477] [Graal] Add --initialize-at-run-time to config to stop GRAAL builds failing (@askonomm)
* [#482 #483] [Client] Fix java version parsing for JDK 17 (@pmonks)
* [#401 #481] [Client] mark Request as connected when reusing keepalive (@xwang1498)

## Everything since `v2.6.0-alpha1`

* [#469 #489] [Fix] [Client] Properly unrecycle req when kept-alive conn wasn't able to be reused (@xwang1498)

---

# v2.6.0-RC1 (2022 May 28)

```clojure
[http-kit "2.6.0-RC1"]
```

> Non-breaking maintenance release with some fixes and minor features
> See [here](https://github.com/taoensso/encore#recommended-steps-after-any-significant-dependency-update) recommended steps when updating any Clojure/Script dependencies.

## Changes since `v2.5.3`

* [#476] [Server] Optimization: change buildRequestMap to create a PersistentHashMap directly (@bsless)

## New since `v2.5.3`

* [#471 #472] [Client] Add option to not automatically add Accept-Content header (@MarcoNicolodi)

## Fixes since `v2.5.3`

* [#469 #489] [Client] Properly unrecycle req when kept-alive conn wasn't able to be reused (@xwang1498)
* [#475 #477] [Graal] Add --initialize-at-run-time to config to stop GRAAL builds failing (@askonomm)
* [#482 #483] [Client] Fix java version parsing for JDK 17 (@pmonks)
* [#401 #481] [Client] mark Request as connected when reusing keepalive (@xwang1498)

## Everything since `v2.6.0-alpha1`

* [#469 #489] [Fix] [Client] Properly unrecycle req when kept-alive conn wasn't able to be reused (@xwang1498)

---

# v2.6.0-alpha1 (2021 Oct 16)

```clojure
[http-kit "2.6.0-alpha1"]
```

> Non-breaking maintenance release with some fixes and minor features
> See [here](https://github.com/taoensso/encore#recommended-steps-after-any-significant-dependency-update) recommended steps when updating any Clojure/Script dependencies.

## Changes since `v2.5.3`

* [#476] [Server] Optimization: change buildRequestMap to create a PersistentHashMap directly (@bsless)

## New since `v2.5.3`

* [#471 #472] [Client] Add option to not automatically add Accept-Content header (@MarcoNicolodi)

## Fixes since `v2.5.3`

* [#475 #477] [Graal] Add --initialize-at-run-time to config to stop GRAAL builds failing (@askonomm)
* [#482 #483] [Client] Fix java version parsing for JDK 17 (@pmonks)
* [#401 #481] [Client] mark Request as connected when reusing keepalive (@xwang1498)

---

# v2.5.3 (2021 Feb 21)

```clojure
[http-kit "2.5.3"]
```

> Non-breaking hotfix release.
> See [here](https://github.com/taoensso/encore#recommended-steps-after-any-significant-dependency-update) recommended steps when updating any Clojure/Script dependencies.

## Fixes since `v2.5.2`

* [#462 #437] Fix project.clj compiler option to support older JVMs (e.g. Java 8)

---

# v2.5.2 (2021 Feb 19)

```clojure
[http-kit "2.5.2"]
```

> Non-breaking hotfix release.
> See [here](https://github.com/taoensso/encore#recommended-steps-after-any-significant-dependency-update) recommended steps when updating any Clojure/Script dependencies.

## Fixes since `v2.5.1`

* [#457 #456] [Client] Fix race condition in clientContext initialization (@bsless)

---

# v2.5.1 (2021 Jan 14)

```clojure
[http-kit "2.5.1"]
```

> Non-breaking hotfix release.
> See [here](https://github.com/taoensso/encore#recommended-steps-after-any-significant-dependency-update) recommended steps when updating any Clojure/Script dependencies.

## Fixes since `v2.5.0`

* [#455] [Client] Fix Java version parsing used to set default client `hostname-verification?` option (@aiba)

---

# v2.5.0 (2020 Sep 18)

```clojure
[http-kit "2.5.0"]
```

> **Bumps minimum JVM version from 1.6 to 1.7**. _Should_ otherwise be non-breaking.  
> See [here](https://github.com/taoensso/encore#recommended-steps-after-any-significant-dependency-update) recommended steps when updating any Clojure/Script dependencies.

Identical to `v2.5.0-RC1`.

## Changes since `v2.4.0`

* **BREAKING**: bump minimum JVM version from 1.6 to 1.7
* [#438 #439][Server] Stop using `sun.misc.Unsafe` (@kirked)

## New since `v2.4.0`

* [#434][Client] GraalVM Native Image Compatibility: move SSL initialisation to constructor (@alekcz)
* [#433 #432 #129] [Server] Configurable server header (@barkanido)
* [#441][Server] Add 1-arity `server-stop!`

## Fixes since `v2.4.0`

* [#429] Fix flaky server-status tests
* [Server][Tests] Fix lint issue with newer JDKs

---

# Earlier releases

See [here](https://github.com/http-kit/http-kit/releases) for earlier releases.
