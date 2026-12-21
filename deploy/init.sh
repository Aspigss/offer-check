#!/bin/sh
set -eu
cd "$(dirname "$0")"
if [ ! -f offer-check.jar ]; then
    if [ -f ../backend/target/offer-check.jar ]; then
        cp ../backend/target/offer-check.jar offer-check.jar
    else
        echo 'Missing offer-check.jar. Use the server bundle or build from source first.' >&2
        exit 1
    fi
fi
chmod 644 offer-check.jar
if [ -e .env ]; then
    echo 'Existing .env retained. No password was overwritten.'
    exit 0
fi
umask 077
command -v openssl >/dev/null || { echo 'Please install OpenSSL first.' >&2; exit 1; }
app_pw=$(openssl rand -hex 24)
root_pw=$(openssl rand -hex 32)
review_pw=$(openssl rand -hex 18)
set -C
cat > .env <<EOF
DB_PASSWORD=$app_pw
DB_ROOT_PASSWORD=$root_pw
REVIEWER_LOGIN=mentor
REVIEWER_PASSWORD=$review_pw
APP_REGISTRATION=true
WEB_PORT=18201
DOMAIN=
EOF
echo 'Private .env created. Store it securely. The reviewer password applies at first boot only.'
echo 'Next: docker compose up -d --wait'
