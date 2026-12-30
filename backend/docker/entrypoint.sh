#!/usr/bin/env sh
set -eu

cd /var/www/html

if [ ! -f .env ] && [ -f .env.example ]; then
    cp .env.example .env
fi

if [ -z "${APP_KEY:-}" ]; then
    CURRENT_KEY=""
    if [ -f .env ]; then
        CURRENT_KEY=$(grep -E '^APP_KEY=' .env | head -n 1 | cut -d '=' -f 2- || true)
    fi
    if [ -z "$CURRENT_KEY" ]; then
        GENERATED_KEY=$(php artisan key:generate --show --no-interaction)
        export APP_KEY="$GENERATED_KEY"
        if [ -f .env ]; then
            sed -i "s|^APP_KEY=.*|APP_KEY=${GENERATED_KEY}|" .env || true
        fi
    else
        export APP_KEY="$CURRENT_KEY"
    fi
fi

mkdir -p storage/framework/cache storage/framework/sessions storage/framework/views storage/logs bootstrap/cache
chmod -R 775 storage bootstrap/cache || true

rm -rf public/storage
php artisan storage:link --no-interaction || true

php artisan migrate --force --no-interaction
php artisan db:seed --force --no-interaction

exec php artisan serve --host=0.0.0.0 --port=8000
