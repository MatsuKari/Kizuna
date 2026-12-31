# Kizuna

Mod original para Minecraft 1.12.2 (Forge e Cleanroom): amigos e chat, mundo hospedado por ICE, skins, capas, emotes e visualizador de fotos. Sem vínculo com o Essential ou a Mojang.

![Prévia](docs/preview.jpg)

## Uso

```text
KIZUNA 1.0.0 para Minecraft 1.12.2 (Forge 14.23.5.2860 ou Cleanroom 0.7.21)
Mod original de MatsuKari, com as mesmas funções principais do Essential. Não usa código nem imagens dele.

INSTALAR
Coloque Kizuna-1.12.2-1.0.0.jar na pasta mods. Os amigos também precisam do mod.
No servidor dedicado é opcional: com ele, skins, capas e emotes aparecem para todos que têm o mod.
Sem ele, os emotes só chegam aos seus amigos, e as skins e capas escolhidas não chegam a ninguém.

USAR
Menu principal e menu de pausa: Hospedar, Amigos, Visual, Fotos e Ajustes.
Amigos: passe o seu código para o amigo e adicione o dele. Quando ele aceitar, dá para conversar e entrar no mundo.
Hospedar: escolha o mundo, marque quem convidar e clique em Abrir mundo. Ninguém precisa abrir porta no roteador.
Visual: skins (.png 64x64), capas e emotes. Os arquivos ficam em .kizuna, na sua pasta de usuário.
Emotes: tecla G. São 20. Botão direito na roda para editar.
As teclas de Amigos, Visual e Fotos podem ser definidas nos controles do jogo.

SKIN E CAPA
A skin é enviada para a sua conta da Mojang. Se isso falhar, vale só para quem tem o mod.
As capas do guarda-roupa só aparecem para quem tem o mod.

REDE E PRIVACIDADE
Não há servidor próprio. Convites, presença e chat passam por servidores MQTT públicos
(broker.emqx.io, broker.hivemq.com, test.mosquitto.org). O conteúdo vai cifrado e só o amigo consegue ler,
mas esses servidores veem o seu IP e podem ficar fora do ar. Dá para trocar em config/kizuna.cfg.
O mundo é hospedado por conexão direta (ICE): o amigo que entra e você ficam sabendo o IP um do outro.
Se os dois estiverem em redes com NAT restritivo (comum em 4G e CGNAT), a conexão direta pode falhar.
Nesse caso é preciso configurar um servidor TURN em Ajustes; basta um dos lados.
Não apague nem envie a pasta .kizuna/accounts: ela guarda a chave da sua identidade.

NÃO TESTADO
Servidores MQTT e STUN públicos pela internet, envio de skin para uma conta real, modpack grande e Windows.
```

## Compilar

Precisa do JDK 25 para o Gradle e do JDK 8 para o código:

```sh
./gradlew build
```

O `.jar` sai em `build/libs/`.
