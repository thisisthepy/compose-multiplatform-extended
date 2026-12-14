#!/usr/bin/env bash
# Tests central_bundle.py on a small Maven repository written here: what a complete bundle
# looks like passes, and each gap Central refuses (or a consumer would trip on) fails with
# its own message.
#
# Usage: extended/publish/tests/central-bundle.test.sh   (needs python3 and gpg)
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
tool="$here/../central_bundle.py"
work="$(mktemp -d "${RUNNER_TEMP:-$here}/cbt.XXXXXX")"
# gpg-agent's socket lives in GNUPGHOME, and an absolute path deep in a checkout can be
# longer than a socket name may be; a relative one from inside the work directory is not.
cd "$work"
export GNUPGHOME=gnupg
trap 'gpgconf --kill gpg-agent 2>/dev/null || true; rm -rf "$work"' EXIT
"$here/../throwaway-key.sh" "$GNUPGHOME" > /dev/null

failures=0
pass() { echo "ok    $1"; }
fail() { echo "FAIL  $1" >&2; failures=$((failures + 1)); }

V=1.11.1-ext.1
pom() { # <file> <group> <artifact> <version> [packaging] [extra xml]
    cat > "$1" <<XML
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
  <modelVersion>4.0.0</modelVersion>
  <groupId>$2</groupId>
  <artifactId>$3</artifactId>
  <version>$4</version>
  <packaging>${5:-jar}</packaging>
  ${6:-}
</project>
XML
}
jar() { # <file> [entry]
    python3 -I - "$1" "${2:-}" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1], "w") as z:
    z.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\n\r\n")
    if sys.argv[2]:
        z.writestr(sys.argv[2], "implementation-class=Example\n")
PY
}

# A repository like the ones the builds leave: a KMP root whose module points at a target,
# the target with a klib, a Gradle plugin with its marker, and something outside the namespace
# that must not be staged.
make_repo() {
    local repo="$1" d
    d="$repo/org/thisisthepy/compose/ui/ui/$V"; mkdir -p "$d"
    pom "$d/ui-$V.pom" org.thisisthepy.compose.ui ui "$V"
    jar "$d/ui-$V.jar"
    cat > "$d/ui-$V.module" <<JSON
{"formatVersion":"1.1","component":{"group":"org.thisisthepy.compose.ui","module":"ui","version":"$V"},
 "variants":[{"name":"linuxX64ApiElements-published","available-at":{"url":"../../ui-linuxx64/$V/ui-linuxx64-$V.module","group":"org.thisisthepy.compose.ui","module":"ui-linuxx64","version":"$V"}},
             {"name":"metadataApiElements","files":[{"name":"ui-$V.jar","url":"ui-$V.jar"}]}]}
JSON
    d="$repo/org/thisisthepy/compose/ui/ui-linuxx64/$V"; mkdir -p "$d"
    pom "$d/ui-linuxx64-$V.pom" org.thisisthepy.compose.ui ui-linuxx64 "$V" klib \
        "<dependencies><dependency><groupId>org.thisisthepy.compose.ui</groupId><artifactId>ui</artifactId><version>$V</version></dependency></dependencies>"
    echo klib > "$d/ui-linuxx64-$V.klib"
    jar "$d/ui-linuxx64-$V-sources.jar"
    d="$repo/org/thisisthepy/compose/compose-gradle-plugin/$V"; mkdir -p "$d"
    pom "$d/compose-gradle-plugin-$V.pom" org.thisisthepy.compose compose-gradle-plugin "$V"
    jar "$d/compose-gradle-plugin-$V.jar" META-INF/gradle-plugins/org.thisisthepy.compose.properties
    d="$repo/org/thisisthepy/compose/org.thisisthepy.compose.gradle.plugin/$V"; mkdir -p "$d"
    pom "$d/org.thisisthepy.compose.gradle.plugin-$V.pom" org.thisisthepy.compose org.thisisthepy.compose.gradle.plugin "$V" pom
    d="$repo/org/jetbrains/skiko/skiko-awt/0.144.6.1"; mkdir -p "$d"
    pom "$d/skiko-awt-0.144.6.1.pom" org.jetbrains.skiko skiko-awt 0.144.6.1
    echo junk > "$repo/org/thisisthepy/compose/ui/ui/maven-metadata-local.xml"
}

build() { # <name> -> stages, signs; prints the staging dir
    local repo="$work/$1-repo" out="$work/$1-out"
    rm -rf "$repo" "$out"
    make_repo "$repo"
    python3 -I "$tool" stage --from "$repo" --out "$out" --project thisisthepy/example > "$work/$1-stage.log"
    python3 -I "$tool" sign "$out" > /dev/null
    echo "$out"
}

expect_fail() { # <description> <pattern> <dir> [validate args]
    local description="$1" pattern="$2" out="$3"; shift 3
    if python3 -I "$tool" validate "$out" "$@" > "$work/log" 2>&1; then
        fail "$description: validate passed"; cat "$work/log" >&2
    elif grep -q -- "$pattern" "$work/log"; then
        pass "$description"
    else
        fail "$description: no '$pattern' in"; cat "$work/log" >&2
    fi
}

out="$(build good)"
if python3 -I "$tool" validate "$out" --version "$V" --require org.thisisthepy.compose.ui:ui --verify-signatures > "$work/log"; then
    pass "a complete bundle validates, signatures included"
else
    fail "a complete bundle does not validate"; cat "$work/log" >&2
fi
[[ ! -e "$out/org/jetbrains" ]] && pass "nothing outside org.thisisthepy is staged" || fail "org.jetbrains was staged"
[[ ! -e "$out/org/thisisthepy/compose/ui/ui/maven-metadata-local.xml" ]] && pass "local repository metadata is left out" || fail "maven-metadata-local.xml was staged"
grep -q "<scm>" "$out/org/thisisthepy/compose/ui/ui/$V/ui-$V.pom" && pass "the POM gets scm" || fail "no scm in the POM"
# The fixture's POMs have no marker, as a POM this tool rewrote before had none.
grep -q "do_not_remove: published-with-gradle-metadata" "$out/org/thisisthepy/compose/ui/ui/$V/ui-$V.pom" &&
    pass "a POM with a .module beside it gets the Gradle metadata marker" || fail "no Gradle metadata marker in the POM of a component with a .module"
grep -q "published-with-gradle-metadata" "$out/org/thisisthepy/compose/compose-gradle-plugin/$V/compose-gradle-plugin-$V.pom" &&
    fail "a POM without a .module got the Gradle metadata marker" || pass "a POM without a .module gets no marker"
grep -q "empty org/thisisthepy/compose/ui/ui-linuxx64/$V/ui-linuxx64-$V-javadoc.jar" "$work/good-stage.log" &&
    pass "an empty javadoc jar is added and reported" || fail "the empty javadoc jar is not reported"
grep -q "ui-linuxx64-$V-sources.jar" "$work/good-stage.log" && fail "an existing sources jar was replaced" || pass "an existing sources jar is kept"
python3 -I "$tool" zip "$out" "$work/bundle.zip" > /dev/null
python3 -I -c 'import sys, zipfile; n = zipfile.ZipFile(sys.argv[1]).namelist(); sys.exit(0 if any(x.startswith("org/thisisthepy/compose/ui/ui/") and x.endswith(".pom.asc") for x in n) else 1)' "$work/bundle.zip" &&
    pass "the bundle zip is in Maven layout" || fail "the bundle zip layout"

expect_fail "the release version is enforced" "not 1.11.1-ext.2" "$out" --version 1.11.1-ext.2
expect_fail "a required coordinate is enforced" "required, and not in the bundle" "$out" --require org.thisisthepy.compose.skiko:skiko-awt

out="$(build nomarker)"; pom_file="$out/org/thisisthepy/compose/ui/ui/$V/ui-$V.pom"
grep -v "published-with-gradle-metadata" "$pom_file" > "$pom_file.new" && mv "$pom_file.new" "$pom_file"
python3 -I "$tool" sign "$out" > /dev/null
expect_fail "a POM that lost the Gradle metadata marker fails" "lacks the 'do_not_remove: published-with-gradle-metadata'" "$out"

out="$(build noasc)"; rm "$out/org/thisisthepy/compose/ui/ui/$V/ui-$V.jar.asc"
expect_fail "a missing signature fails" "has no .asc" "$out"
out="$(build nosha1)"; rm "$out/org/thisisthepy/compose/ui/ui/$V/ui-$V.pom.sha1"
expect_fail "a missing sha1 fails" "has no .sha1" "$out"
# Central requires .md5 and .sha1 and only takes .sha256 and .sha512; every file counts against
# the namespace's file limit, so sign writes the two it requires unless asked for all four.
out="$(build twosums)"; d="$out/org/thisisthepy/compose/ui/ui/$V"
[[ -f "$d/ui-$V.pom.md5" && -f "$d/ui-$V.pom.sha1" && ! -e "$d/ui-$V.pom.sha256" && ! -e "$d/ui-$V.pom.sha512" ]] &&
    pass "sign writes .md5 and .sha1 and no .sha256 or .sha512" || fail "sign wrote other checksums than .md5 and .sha1"
python3 -I "$tool" sign "$out" --all-checksums > /dev/null
[[ -f "$d/ui-$V.pom.sha256" && -f "$d/ui-$V.pom.sha512" ]] &&
    pass "sign --all-checksums writes .sha256 and .sha512 as well" || fail "sign --all-checksums"
echo 0 > "$d/ui-$V.jar.sha256"
expect_fail "a .sha256 that is there and wrong fails" "sha256 does not match" "$out"
out="$(build badmd5)"; echo 0 > "$out/org/thisisthepy/compose/ui/ui/$V/ui-$V.jar.md5"
expect_fail "a wrong checksum fails" "md5 does not match" "$out"
out="$(build tampered)"; echo x >> "$out/org/thisisthepy/compose/ui/ui-linuxx64/$V/ui-linuxx64-$V.klib"
expect_fail "a signature that does not verify fails" "does not verify" "$out" --verify-signatures
out="$(build nojavadoc)"; rm "$out/org/thisisthepy/compose/ui/ui/$V/ui-$V-javadoc.jar"
expect_fail "a missing javadoc jar fails" "no javadoc jar" "$out"
out="$(build dangling)"; rm -r "$out/org/thisisthepy/compose/ui/ui-linuxx64"
expect_fail "a variant pointing at an unpublished target fails" "linuxX64ApiElements-published points at" "$out"
out="$(build nomarker)"; rm -r "$out/org/thisisthepy/compose/org.thisisthepy.compose.gradle.plugin"
expect_fail "a plugin without its marker fails" "marker" "$out"
out="$(build nodesc)"
p="$out/org/thisisthepy/compose/ui/ui/$V/ui-$V.pom"
python3 -I - "$p" <<'PY'
import re, sys
text = open(sys.argv[1]).read()
open(sys.argv[1], "w").write(re.sub(r"<description>.*?</description>", "", text, flags=re.S))
PY
expect_fail "a POM without a description fails" "no description" "$out"

for bad in 1.11.1-SNAPSHOT 1.11.1-ext.1-dev 0.1.0; do
    repo="$work/v-repo"; out="$work/v-out"; rm -rf "$repo" "$out"
    d="$repo/org/thisisthepy/compose/window/common/$bad"; mkdir -p "$d"
    pom "$d/common-$bad.pom" org.thisisthepy.compose.window common "$bad" pom
    python3 -I "$tool" stage --from "$repo" --out "$out" > /dev/null
    python3 -I "$tool" sign "$out" > /dev/null
    expect_fail "version $bad is refused" "common:$bad" "$out"
done

repo="$work/g-repo"; out="$work/g-out"; rm -rf "$repo" "$out"
d="$repo/org/thisisthepy/compose/window/common/$V"; mkdir -p "$d"
pom "$d/common-$V.pom" org.jetbrains.compose common "$V" pom
python3 -I "$tool" stage --from "$repo" --out "$out" > /dev/null
python3 -I "$tool" sign "$out" > /dev/null
expect_fail "a POM whose group is not its directory's fails" "groupId is 'org.jetbrains.compose'" "$out"

# Two repositories with the same file: the first one named wins.
a="$work/a-repo"; b="$work/b-repo"; out="$work/ab-out"; rm -rf "$a" "$b" "$out"
make_repo "$a"; make_repo "$b"
echo other > "$b/org/thisisthepy/compose/ui/ui-linuxx64/$V/ui-linuxx64-$V.klib"
python3 -I "$tool" stage --from "$a" --from "$b" --out "$out" > "$work/log"
[[ "$(cat "$out/org/thisisthepy/compose/ui/ui-linuxx64/$V/ui-linuxx64-$V.klib")" == klib ]] && grep -q "kept the copy" "$work/log" &&
    pass "the first repository wins a conflict, and it is reported" || fail "conflict handling"

# A root that lists a target the release does not build, and a constraint on a sibling the
# release does not publish: both are taken out at staging, and listed. A real dependency on a
# missing fork artifact is not, so validate still catches it.
repo="$work/prune-repo"; out="$work/prune-out"; rm -rf "$repo" "$out"
make_repo "$repo"
m="$repo/org/thisisthepy/compose/ui/ui/$V/ui-$V.module"
python3 -I - "$m" "$V" <<'PY2'
import json, sys
path, v = sys.argv[1:]
m = json.load(open(path))
m["variants"].append({"name": "iosArm64ApiElements-published", "available-at": {"url": f"../../ui-iosarm64/{v}/ui-iosarm64-{v}.module", "group": "org.thisisthepy.compose.ui", "module": "ui-iosarm64", "version": v}})
m["variants"][1]["dependencyConstraints"] = [{"group": "org.thisisthepy.compose.ui", "module": "ui-unpublished", "version": {"requires": v}}]
json.dump(m, open(path, "w"))
PY2
p="$repo/org/thisisthepy/compose/ui/ui/$V/ui-$V.pom"
python3 -I - "$p" "$V" <<'PY2'
import sys
path, v = sys.argv[1:]
text = open(path).read().replace("</project>",
    f"<dependencyManagement><dependencies><dependency><groupId>org.thisisthepy.compose.ui</groupId><artifactId>ui-unpublished</artifactId><version>{v}</version></dependency></dependencies></dependencyManagement></project>")
open(path, "w").write(text)
PY2
python3 -I "$tool" stage --from "$repo" --out "$out" > "$work/log"
python3 -I "$tool" sign "$out" > /dev/null
if python3 -I "$tool" validate "$out" > "$work/vlog" && grep -q "prune org.thisisthepy.compose.ui:ui:$V: constraint on ui-unpublished, variant on ui-iosarm64" "$work/log" &&
    ! grep -q "ui-iosarm64\|ui-unpublished" "$out/org/thisisthepy/compose/ui/ui/$V/ui-$V.module" "$out/org/thisisthepy/compose/ui/ui/$V/ui-$V.pom"; then
    pass "variants and constraints on what is not staged are taken out and listed"
else
    fail "pruning"; cat "$work/log" "$work/vlog" >&2
fi
grep -q "linuxX64ApiElements-published" "$out/org/thisisthepy/compose/ui/ui/$V/ui-$V.module" &&
    pass "a variant on a staged target is kept" || fail "a staged target's variant was pruned"

# --skip-target: a target's components are left out and the root loses its variant for it,
# so a release carries only the targets its consumers use. wasm-js is not js.
repo="$work/skip-repo"; out="$work/skip-out"; rm -rf "$repo" "$out"
make_repo "$repo"
for t in js wasm-js; do
    d="$repo/org/thisisthepy/compose/ui/ui-$t/$V"; mkdir -p "$d"
    pom "$d/ui-$t-$V.pom" org.thisisthepy.compose.ui "ui-$t" "$V" klib
    echo klib > "$d/ui-$t-$V.klib"
    cat > "$d/ui-$t-$V.module" <<JSON
{"formatVersion":"1.1","component":{"url":"../../ui/$V/ui-$V.module","group":"org.thisisthepy.compose.ui","module":"ui","version":"$V"},
 "variants":[{"name":"${t}ApiElements-published","files":[{"name":"ui-$t-$V.klib","url":"ui-$t-$V.klib"}]}]}
JSON
done
python3 -I - "$repo/org/thisisthepy/compose/ui/ui/$V/ui-$V.module" "$V" <<'PY2'
import json, sys
path, v = sys.argv[1:]
m = json.load(open(path))
for t, name in (("js", "jsApiElements-published"), ("wasm-js", "wasmJsApiElements-published")):
    m["variants"].append({"name": name, "available-at": {"url": f"../../ui-{t}/{v}/ui-{t}-{v}.module", "group": "org.thisisthepy.compose.ui", "module": f"ui-{t}", "version": v}})
json.dump(m, open(path, "w"))
PY2
python3 -I "$tool" stage --from "$repo" --out "$out" --skip-target js --skip-target tvosArm64 > "$work/log"
python3 -I "$tool" sign "$out" > /dev/null
root="$out/org/thisisthepy/compose/ui/ui/$V/ui-$V.module"
if [[ ! -e "$out/org/thisisthepy/compose/ui/ui-js" && -d "$out/org/thisisthepy/compose/ui/ui-wasm-js" ]] &&
    grep -q "skip  org.thisisthepy.compose.ui:ui-js:$V" "$work/log" && ! grep -q '"jsApiElements-published"' "$root" &&
    grep -q wasmJsApiElements-published "$root" && grep -q linuxX64ApiElements-published "$root" &&
    python3 -I "$tool" validate "$out" --verify-signatures > "$work/vlog"; then
    pass "a skipped target's components and root variant are left out, wasm-js and linuxX64 kept"
else
    fail "skip-target"; cat "$work/log" "$work/vlog" >&2
fi

# A dev build: every version, and every reference to one, gets the suffix.
S=-dev.0123abc
repo="$work/dev-repo"; out="$work/dev-out"; rm -rf "$repo" "$out"
make_repo "$repo"
python3 -I "$tool" stage --from "$repo" --out "$out" --dev-suffix="$S" > "$work/log"
python3 -I "$tool" sign "$out" --checksums-only > /dev/null
if python3 -I "$tool" validate "$out" --dev="$S" --unsigned > "$work/log"; then
    pass "a dev build validates without signatures"
else
    fail "a dev build does not validate"; cat "$work/log" >&2
fi
d="$out/org/thisisthepy/compose/ui/ui/$V$S"
[[ -f "$d/ui-$V$S.module" && -f "$d/ui-$V$S.jar" && ! -e "$out/org/thisisthepy/compose/ui/ui/$V" ]] &&
    pass "dev directories and file names carry the suffix" || fail "dev renaming of directories and files"
python3 -I - "$d/ui-$V$S.module" "$V$S" <<'PY2' && pass "the dev module's component, available-at and files carry the suffix" || fail "dev module rewrite"
import json, sys
m = json.load(open(sys.argv[1])); v = sys.argv[2]
assert m["component"]["version"] == v
at = m["variants"][0]["available-at"]
assert at["version"] == v and at["url"] == f"../../ui-linuxx64/{v}/ui-linuxx64-{v}.module", at
assert m["variants"][1]["files"][0]["url"] == f"ui-{v}.jar"
PY2
grep -q "<version>$V$S</version>" "$out/org/thisisthepy/compose/ui/ui-linuxx64/$V$S/ui-linuxx64-$V$S.pom" &&
    ! grep -q "<version>$V</version>" "$out/org/thisisthepy/compose/ui/ui-linuxx64/$V$S/ui-linuxx64-$V$S.pom" &&
    pass "the dev POM's dependency on a fork artifact carries the suffix" || fail "dev POM rewrite"
expect_fail "a dev build is never a release" "local -dev build" "$out" --unsigned

# A reference left at the release version is caught even when that version is in the bundle.
p="$out/org/thisisthepy/compose/ui/ui-linuxx64/$V$S/ui-linuxx64-$V$S.pom"
sed -i.bak "s|<version>$V$S</version>|<version>$V</version>|g" "$p"; rm -f "$p.bak"
python3 -I - "$p" "$V" "$S" <<'PY2'
import re, sys
path, v, s = sys.argv[1:]
text = open(path).read()
# the POM's own version back to dev, the dependency left at the release
text = text.replace(f"<version>{v}</version>", f"<version>{v}{s}</version>", 1)
open(path, "w").write(text)
PY2
python3 -I "$tool" sign "$out" --checksums-only > /dev/null
expect_fail "a dev POM naming a release fork version fails" "fork version without $S" "$out" --dev="$S" --unsigned

# A two-commit suffix (a plugin built against a core dev build) is a dev build too.
repo2="$work/dev2-repo"; out="$work/dev2-out"; rm -rf "$repo2" "$out"
make_repo "$repo2"
S2=-dev.0123abcdef.fedcba9876
python3 -I "$tool" stage --from "$repo2" --out "$out" --dev-suffix="$S2" > /dev/null
python3 -I "$tool" sign "$out" --checksums-only > /dev/null
python3 -I "$tool" validate "$out" --dev="$S2" --unsigned > "$work/log" &&
    pass "a two-commit dev suffix validates" || { fail "a two-commit dev suffix"; cat "$work/log" >&2; }
if python3 -I "$tool" stage --from "$repo2" --out "$work/dev3-out" --dev-suffix=-dev.main > "$work/log" 2>&1; then
    fail "a dev suffix that is not a commit was accepted"
else
    pass "a dev suffix that is not a commit is refused"
fi

# put: files reach the server, each POM after its component's files, then maven-metadata.xml.
out="$work/dev-out2"; rm -rf "$out"
python3 -I "$tool" stage --from "$repo" --out "$out" --dev-suffix="$S" > /dev/null
python3 -I "$tool" sign "$out" --checksums-only > /dev/null
python3 -I - "$work/server.log" > "$work/port" <<'PY2' &
import http.server, sys, threading
log = open(sys.argv[1], "w")
class H(http.server.BaseHTTPRequestHandler):
    def do_PUT(self):
        auth = self.headers.get("Authorization", "")
        self.rfile.read(int(self.headers.get("Content-Length", 0)))
        log.write(f"PUT {self.path} {auth}\n"); log.flush()
        self.send_response(201 if auth.startswith("Basic ") else 401); self.end_headers()
    def do_GET(self):
        log.write(f"GET {self.path}\n"); log.flush()
        self.send_response(404); self.end_headers()
    def log_message(self, *a): pass
server = http.server.HTTPServer(("127.0.0.1", 0), H)
print(server.server_address[1], flush=True)
server.serve_forever()
PY2
server=$!
for _ in 1 2 3 4 5 6 7 8 9 10; do [[ -s "$work/port" ]] && break; sleep 0.3; done
if MAVEN_USERNAME=u MAVEN_PASSWORD=p python3 -I "$tool" put "$out" "http://127.0.0.1:$(cat "$work/port")/maven" > "$work/log" 2>&1; then
    pom_line="$(grep -n "PUT /maven/org/thisisthepy/compose/ui/ui/$V$S/ui-$V$S.pom " "$work/server.log" | cut -d: -f1)"
    jar_line="$(grep -n "PUT /maven/org/thisisthepy/compose/ui/ui/$V$S/ui-$V$S.jar " "$work/server.log" | cut -d: -f1)"
    meta_line="$(grep -n "PUT /maven/org/thisisthepy/compose/ui/ui/maven-metadata.xml " "$work/server.log" | cut -d: -f1)"
    if [[ -n "$pom_line" && -n "$jar_line" && -n "$meta_line" && "$jar_line" -lt "$pom_line" && "$pom_line" -lt "$meta_line" ]] &&
        ! grep -q "PUT .* Basic$" "$work/server.log"; then
        pass "put uploads files, then the POM, then maven-metadata.xml, with credentials"
    else
        fail "put order or credentials"; cat "$work/server.log" >&2
    fi
else
    fail "put failed"; cat "$work/log" >&2
fi
kill "$server" 2>/dev/null || true

# A later host that adds a target is fine; one whose root module differs stops staging. The
# plugin's group can be left out.
a="$work/h1-repo"; b="$work/h2-repo"; out="$work/h-out"; rm -rf "$a" "$b" "$out"
make_repo "$a"; make_repo "$b"
d="$b/org/thisisthepy/compose/ui/ui-mingwx64/$V"; mkdir -p "$d"
pom "$d/ui-mingwx64-$V.pom" org.thisisthepy.compose.ui ui-mingwx64 "$V" klib
echo klib > "$d/ui-mingwx64-$V.klib"
if python3 -I "$tool" stage --from "$a" --from "$b" --out "$out" --exclude-group org.thisisthepy.compose > "$work/log" &&
    [[ -f "$out/org/thisisthepy/compose/ui/ui-mingwx64/$V/ui-mingwx64-$V.klib" ]]; then
    pass "a later host adds the targets it builds"
else
    fail "a later host's targets"; cat "$work/log" >&2
fi
[[ ! -e "$out/org/thisisthepy/compose/compose-gradle-plugin" && -e "$out/org/thisisthepy/compose/ui" ]] &&
    pass "an excluded group is left out, and only that group" || fail "--exclude-group"
python3 -I - "$b/org/thisisthepy/compose/ui/ui/$V/ui-$V.module" <<'PY2'
import json, sys
m = json.load(open(sys.argv[1])); m["variants"] = m["variants"][:1]
json.dump(m, open(sys.argv[1], "w"))
PY2
rm -rf "$out"
if python3 -I "$tool" stage --from "$a" --from "$b" --out "$out" > "$work/log" 2>&1; then
    fail "a root that differs between hosts was staged"
else
    grep -q "ui-$V.module: .* has another copy" "$work/log" && pass "a root that differs between hosts stops staging" ||
        { fail "differing root message"; cat "$work/log" >&2; }
fi

if [[ $failures -gt 0 ]]; then
    echo "$failures failure(s)" >&2
    exit 1
fi
echo "all passed"
