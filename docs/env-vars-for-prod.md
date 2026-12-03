# Production environment variables (`prod` profile)

Used by [`docker-compose.yml`](../docker-compose.yml) and [`application-prod.properties`](../src/main/resources/application-prod.properties).
Put them in a `.env` file next to `docker-compose.yml` (start from [`.env.example`](../.env.example)) or export them before starting the app.
Never commit real values. `.env` is gitignored and excluded from the Docker build context.

```bash
# Spring profile
export SPRING_PROFILES_ACTIVE="prod"

# Persistent remember-me signing key (required, >= 32 characters, no default): openssl rand -base64 48
# The app refuses to start when it is missing, shorter than 32 characters or a known placeholder.
export SECRET_KEY="<remember-me-signing-key>"

# Public origin used to build password reset links (required, no default; scheme and host, no trailing slash)
export APP_BASE_URL="https://<your-domain>"

# MySQL (DB_USERNAME and DB_PASSWORD are required; there is no root/empty fallback)
export DB_NAME="farmasterrae"
export DB_HOST="db"                          # default: localhost
export DB_PORT="3306"                        # default: 3306
export DB_USERNAME="farmasterrae_user"
export DB_PASSWORD="<db-password>"
export MYSQL_ROOT_PASSWORD="<mysql-root-password>"    # MySQL container only; must differ from DB_PASSWORD
export DB_SSL_MODE="PREFERRED"               # optional: PREFERRED (default), REQUIRED, VERIFY_CA, VERIFY_IDENTITY
export HIBERNATE_DDL_AUTO="update"           # optional: default update; use validate once the schema exists

# First ADMIN account (optional). Created on startup only if all three are set and no ADMIN exists.
# Password rules: 12-64 characters with at least one uppercase letter, one lowercase letter and one digit
# (symbols and spaces are allowed).
# Remove these values after the first successful start.
export ADMIN_BOOTSTRAP_USERNAME="admin"
export ADMIN_BOOTSTRAP_EMAIL="admin@example.com"
export ADMIN_BOOTSTRAP_PASSWORD="<admin-password>"     # placeholder: rejected as-is

# Gmail SMTP for password recovery (use a Google App Password)
export EMAIL="you@example.com"
export PASSWORD="<smtp-password>"

# AWS S3. Credentials come from the AWS default credentials chain (e.g. the EC2/ECS IAM role);
# static access keys are not used in production.
export AWS_REGION="us-east-1"                # default: us-east-1
export AWS_BUCKET="your-bucket-name"         # default: farmasterrae
```

## What `prod` seeds

Liquibase runs with the `prod` context, which only inserts the `ADMIN` and `USER` profiles.
The demo dataset (users, products, orders and reviews, all with password `123`) needs the `dev` context and only runs in the local `prodminio` stack.
Use the `ADMIN_BOOTSTRAP_*` variables to create the first administrator.

If a production database was seeded by an older version, it may still contain the demo accounts (`admin_juan`, `admin_maria`, `cliente_*`).
Delete or disable them, and change their passwords.

## TLS certificates

Nginx reads `ssl/farmasterrae.crt` (certificate plus chain) and `ssl/farmasterrae.key` from the read-only `./ssl` mount.
The directory is gitignored: provision the files on the server, for example from Let's Encrypt.
Then set `server_name` in [`nginx.conf`](../nginx.conf) to the domain(s) on the certificate.
Requests for any other host name are rejected.
