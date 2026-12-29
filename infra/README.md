## Keycloak

- Консоль: http://localhost:8180 (admin / admin, только для разработки)
- Issuer: http://localhost:8180/realms/marketplace
- JWKS: http://localhost:8180/realms/marketplace/protocol/openid-connect/certs
- Тестовые пользователи: alice/alice, bob/bob

### Получить токен (PowerShell)

    $r = Invoke-RestMethod -Method Post `
      -Uri http://localhost:8180/realms/marketplace/protocol/openid-connect/token `
      -ContentType 'application/x-www-form-urlencoded' `
      -Body @{ grant_type='password'; client_id='marketplace-web'; username='alice'; password='alice' }
    $r.access_token

Содержимое тестового токена можно посмотреть на jwt.io.
