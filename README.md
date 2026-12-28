# Rastro

Para onde vai o meu tempo. Um painel que junta o uso do celular, do PC e das IAs em um lugar só.

**Painel** https://samuelpedroso-dev.github.io/rastro/

## Como funciona

| Parte | Pasta | O que faz |
|---|---|---|
| Painel | `docs` | Mostra o dia, a linha do tempo, as categorias, o uso de IA e os limites |
| Celular | `android` | Lê o histórico de uso do Android a cada 15 segundos com a tela ligada e envia ao banco |
| PC | `docs/pc` | Registra o app em primeiro plano no Windows e reconhece sites de IA no navegador |
| Banco | `banco` | Postgres no Supabase, com regras que só mostram cada linha ao próprio dono |

## Privacidade

O repositório guarda só o código. Os dados ficam no banco e pedem login. São registrados o nome do app, o início e o fim do uso. Texto digitado, títulos de janela, mensagens e telas não são gravados.

Cada aparelho recebe um token que só permite escrever. O banco guarda apenas o resumo criptográfico dele.

## Instalar

1. Crie um projeto no Supabase e rode `banco/01_esquema.sql`.
2. Preencha `docs/config.js` com o endereço e a chave pública.
3. Entre no painel, abra Aparelhos e ligue o celular e o PC.

O APK é gerado pelo GitHub Actions e fica em Releases. A chave de assinatura é de desenvolvimento e está no repositório, então instale somente o APK desta página.

## Artes

| Origem | Arquivos em `docs/img` | Licença |
|---|---|---|
| [Battle for Wesnoth](https://www.wesnoth.org) | zhul, necro, delf, drake, plain, lich, trow, red, httt, httt2 | GPL 2 ou posterior, CC BY SA 4.0 |
| [0 A.D.](https://play0ad.com), Wildfire Games, [wildfiregames.com](https://www.wildfiregames.com) | ad | [CC BY SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/) |
| [SuperTuxKart](https://supertuxkart.net), LCP e QwertyChouskie | stk | CC BY SA 4.0 |
| [Veloren](https://veloren.net) | vel, vel2 | GPL 3 |
| [Endless Sky](https://endless-sky.github.io) | es | GPL 3, CC BY SA 4.0 |
| [Colobot](https://colobot.info) | col | GPL 3 |

As imagens foram recortadas e algumas combinadas.
