#!/bin/sh
# Makes what a broker with a password and with encryption needs, for the tests: an authority of its own, a certificate
# for the name localhost alone, and the store of that authority for Java. Usage: make.sh <folder>
set -eu
here=$(cd "$(dirname "$0")" && pwd)
mkdir -p "$1"
cp "$here/nats.conf" "$1/nats.conf"
cd "$1"
openssl req -x509 -newkey rsa:2048 -nodes -days 7 -subj "/CN=Test authority" -keyout authority.key -out authority.pem 2>/dev/null
openssl req -newkey rsa:2048 -nodes -subj "/CN=localhost" -keyout broker.key -out broker.csr 2>/dev/null
printf 'subjectAltName=DNS:localhost\n' > broker.ext
openssl x509 -req -in broker.csr -CA authority.pem -CAkey authority.key -CAcreateserial -days 7 -extfile broker.ext -out broker.pem 2>/dev/null
rm -f authority.p12
keytool -importcert -noprompt -alias authority -file authority.pem -keystore authority.p12 -storetype PKCS12 -storepass changeit 2>/dev/null
# The broker may run as another user in its container.
chmod a+rx . && chmod a+r broker.key broker.pem nats.conf
