"""key | português | English"""
import os
T = '''
key.emotes|Roda de emotes|Emote wheel
key.social|Amigos|Friends
key.wardrobe|Guarda-roupa|Wardrobe
key.pictures|Screenshots|Pictures
menu.host|Hospedar|Host
menu.invite|Convidar|Invite
menu.social|Amigos|Social
menu.wardrobe|Visual|Wardrobe
menu.pictures|Fotos|Pictures
menu.settings|Ajustes|Settings
cancel|Cancelar|Cancel
delete|Apagar|Delete
delete.title|Apagar %s?|Delete %s?
done|Pronto|Done
close|Fechar|Close
folder|Abrir pasta|Open folder
reload|Atualizar|Reload
social.title|Amigos|Social
social.message|Escreva uma mensagem|Write a message
social.offline|Offline|Offline
social.menu|No menu|In the menu
social.single|Jogando sozinho(a)|Playing alone
social.multi|Em um servidor|On a server
social.hosting|Em %s|In %s
social.waiting|Pedido enviado|Request sent
social.waiting2|O pedido chega quando essa pessoa abrir o jogo.|It arrives when they open the game.
social.wants|Quer ser seu amigo|Wants to be your friend
social.blocked|Bloqueado(a)|Blocked
social.broken|A lista de amigos não abriu. Veja o log do jogo.|The friend list did not open. See the game log.
social.connected|Conectado|Connected
social.connecting|Sem conexão com a rede de amigos|Not connected to the friend network
social.empty|Nenhum amigo ainda.|No friends yet.
social.empty2|Use o botão + acima.|Use the + button above.
social.your_code|Seu código de amigo|Your friend code
social.copy|Copiar código|Copy code
social.copied|Código copiado. Mande para seu amigo.|Code copied. Send it to your friend.
social.choose|Escolha um amigo|Choose a friend
social.remove|Remover|Remove
social.join|Entrar|Join
social.invite|Convidar|Invite
social.invited|Convite enviado para %s|Invite sent to %s
social.accept|Aceitar|Accept
social.refuse|Recusar|Refuse
social.no_messages|Nenhuma mensagem ainda|No messages yet
social.offline_message|Essa pessoa está offline e não vai receber a mensagem.|They are offline and will not get the message.
social.add|Adicionar amigo|Add a friend
social.add_hint|Peça o código da pessoa. Ele aparece|Ask for their code. It is shown at the
social.add_hint2|no canto da tela Amigos dela.|bottom of their Social screen.
social.send|Enviar|Send
social.sent|Pedido enviado|Request sent
social.remove_title|Remover %s?|Remove %s?
social.remove_hint|A conversa também será apagada.|The conversation is deleted too.
social.block|Bloquear|Block
social.error.bad_code|Esse código não é válido.|That code is not valid.
social.error.own_code|Esse é o seu próprio código.|That is your own code.
social.error.already|Vocês já são amigos.|You are already friends.
social.error.full|A lista de amigos está cheia.|The friend list is full.
news.request|Quer ser seu amigo|Wants to be your friend
news.accepted|Agora vocês são amigos|You are friends now
news.online|Entrou no jogo|Is online
news.invite|Convidou você para um mundo|Invited you to a world
news.invite_server|Convidou você para um servidor|Invited you to a server
news.joined|Conectou ao seu mundo|Connected to your world
news.left|Saiu do seu mundo|Left your world
join.title|Entrar no mundo de %s|Joining %s
join.gathering|Descobrindo sua rede...|Looking at your network...
join.calling|Chamando seu amigo...|Calling your friend...
join.connecting|Abrindo conexão direta...|Opening a direct connection...
join.again|De novo|Try again
join.error.no_network|Sem conexão com a rede de amigos.|Not connected to the friend network.
join.error.no_answer|Seu amigo não respondeu.|Your friend did not answer.
join.error.no_answer.help|Ele pode ter fechado o jogo ou perdido a conexão.|They may have closed the game or lost the connection.
join.error.not_hosting|O mundo não está mais aberto.|The world is not open anymore.
join.error.not_invited|Só convidados podem entrar. Peça um convite.|Only invited friends can join. Ask for an invite.
join.error.udp_blocked|Sua rede bloqueia conexões diretas (UDP).|Your network blocks direct connections (UDP).
join.error.udp_blocked.help|Tente outra rede, ou configure um servidor TURN em Ajustes.|Try another network, or set up a TURN server in Settings.
join.error.strict_nat|Seu roteador não aceita conexões diretas (NAT simétrico).|Your router does not allow direct connections (symmetric NAT).
join.error.strict_nat.help|Um servidor TURN em Ajustes resolve. Basta um dos dois configurar.|A TURN server in Settings solves it. Only one of you needs it.
join.error.ice_failed|Não foi possível abrir a conexão direta.|The direct connection could not be opened.
join.error.ice_failed.help|O roteador do seu amigo pode estar bloqueando. Um servidor TURN em Ajustes resolve.|The router of your friend may be blocking it. A TURN server in Settings solves it.
host.title|Hospedar mundo|Host a world
host.no_worlds|Nenhum mundo salvo|No saved worlds
host.current|Este mundo será aberto para seus amigos.|This world will be open to your friends.
host.inside|No seu mundo agora|In your world now
host.nobody|Ninguém ainda|Nobody yet
host.kick|Desconectar|Disconnect
host.stop|Parar de hospedar|Stop hosting
host.mode|Modo de jogo|Game mode
host.cheats|Permitir trapaças|Allow cheats
host.open|Qualquer amigo pode entrar|Any friend can join
host.invite|Convidar|Invite
host.invited|Convidado|Invited
host.no_friends|Adicione amigos na tela Amigos|Add friends in the Social screen
host.start|Abrir mundo|Open world
host.started|Mundo aberto para amigos|World open to friends
host.failed|Não foi possível abrir o mundo|The world could not be opened
wardrobe.title|Guarda-roupa|Wardrobe
wardrobe.skins|Skins|Skins
wardrobe.capes|Capas|Capes
wardrobe.emotes|Emotes|Emotes
wardrobe.player_hint|Nome do jogador|Player name
wardrobe.add_skin|Adicionar skin|Add skin
wardrobe.add_cape|Adicionar capa|Add cape
wardrobe.cape_help|Coloque o PNG da capa (64x32) na pasta e clique em Atualizar.|Put the cape PNG (64x32) in the folder and click Reload.
wardrobe.account_capes|Capas da sua conta (todos veem)|Capes of your account (everyone sees them)
wardrobe.mod_capes|Capas do Kizuna (só quem tem o mod vê)|Kizuna capes (only seen with the mod)
wardrobe.account_skin|Da conta|Account
wardrobe.no_cape|Sem capa|No cape
wardrobe.wheel|Clique em um espaço da roda para trocar o emote|Click a slot of the wheel to change it
wardrobe.wheel_pick|Agora escolha o emote abaixo|Now pick an emote below
wardrobe.turn|Virar|Turn around
wardrobe.key|Tecla: %s|Key: %s
wardrobe.slim|Braços finos|Slim arms
wardrobe.busy|Aguarde...|Please wait...
wardrobe.choose|Escolha ao lado|Choose one
wardrobe.worn|Em uso|In use
wardrobe.wear|Usar|Wear
wardrobe.delete_hint|O arquivo será apagado da pasta.|The file is deleted from the folder.
wardrobe.from_player|Copiar de um jogador|Copy from a player
wardrobe.fetch|Buscar|Fetch
wardrobe.from_file|Ou coloque arquivos PNG na pasta|Or put PNG files in the skins
wardrobe.from_file2|de skins e clique em Pronto.|folder and click Done.
wardrobe.result.uploaded|Skin trocada na sua conta. Todos já podem ver.|Skin changed on your account. Everyone can see it.
wardrobe.result.local_only|Skin em uso, visível para quem tem o mod (sua conta não permitiu o envio).|Skin in use, seen by players with the mod (your account did not allow the upload).
wardrobe.result.local_failed|Skin em uso só no mod: o serviço da Mojang não respondeu.|Skin in use only in the mod: the Mojang service did not answer.
wardrobe.result.too_fast|A Mojang pediu para esperar um pouco antes de trocar de novo.|Mojang asks you to wait a little before changing again.
wardrobe.result.failed|O serviço da Mojang não respondeu.|The Mojang service did not answer.
wardrobe.result.no_account|Sua conta não permitiu a troca.|Your account did not allow the change.
wardrobe.result.not_found|Jogador não encontrado.|Player not found.
wardrobe.result.bad_name|Esse nome não é válido.|That name is not valid.
wardrobe.result.added|Skin adicionada.|Skin added.
wardrobe.result.cape_uploaded|Capa trocada na sua conta.|Cape changed on your account.
wardrobe.result.cape_local|Capa em uso, visível para quem tem o mod.|Cape in use, seen by players with the mod.
wardrobe.result.cape_off|Sem capa.|No cape.
wheel.hint|Emotes|Emotes
wheel.edit|Solte para usar. Botão direito para editar.|Release to play. Right click to edit.
pictures.title|Screenshots|Pictures
pictures.today|Hoje|Today
pictures.yesterday|Ontem|Yesterday
pictures.all|Todas|All
pictures.favorites|Favoritas|Favorites
pictures.favorite|Favorita|Favorite
pictures.bigger|Aumentar|Bigger
pictures.empty|Nenhuma screenshot ainda. Aperte F2 no jogo.|No screenshots yet. Press F2 in the game.
pictures.no_favorites|Nenhuma favorita ainda|No favorites yet
pictures.copy|Copiar imagem|Copy picture
pictures.copied|Imagem copiada|Picture copied
pictures.copy_failed|A área de transferência não está disponível|The clipboard is not available
pictures.loading|Carregando...|Loading...
pictures.broken|Este arquivo não abre|This file does not open
pictures.delete_hint|A imagem sai da pasta screenshots.|The picture leaves the screenshots folder.
pictures.delete_failed|O arquivo não pôde ser apagado|The file could not be deleted
settings.title|Ajustes do Kizuna|Kizuna settings
settings.menus|Menus|Menus
settings.game|No jogo|In the game
settings.network|Rede|Network
settings.menuPlayer|Mostrar seu jogador nos menus|Show your player in the menus
settings.menuButtons|Mostrar os botões nos menus|Show the buttons in the menus
settings.emoteCamera|Câmera frontal durante emotes|Front camera during emotes
settings.showEmotes|Ver emotes de outros jogadores|See emotes of other players
settings.showLooks|Ver skins e capas que outros escolheram no mod|See skins and capes others chose in the mod
settings.notifications|Notificações|Notifications
settings.screenshotPreview|Prévia ao tirar screenshot|Preview after a screenshot
settings.invisible|Aparecer offline para os amigos|Look offline to friends
settings.brokers|Brokers MQTT (os dois amigos precisam de um em comum)|MQTT brokers (both friends need one in common)
settings.stun|Servidores STUN|STUN servers
settings.turn|Servidor TURN (opcional, para redes restritas)|TURN server (optional, for strict networks)
settings.user|Usuário do TURN|TURN user
settings.password|Senha do TURN|TURN password
settings.apply|Aplicar rede|Apply network
settings.applied|Rede atualizada|Network updated
emote.wave|Acenar|Wave
emote.clap|Aplaudir|Clap
emote.point|Apontar|Point
emote.salute|Continência|Salute
emote.facepalm|Facepalm|Facepalm
emote.shrug|Sei lá|Shrug
emote.bow|Reverência|Bow
emote.cheer|Comemorar|Cheer
emote.laugh|Rir|Laugh
emote.cry|Chorar|Cry
emote.sit|Sentar|Sit
emote.lie|Deitar|Lie down
emote.meditate|Meditar|Meditate
emote.groove|Dançar|Groove
emote.disco|Disco|Disco
emote.cossack|Cossaco|Squat dance
emote.robot|Robô|Robot
emote.spin|Pirueta|Spin
emote.backflip|Mortal|Backflip
emote.zombie|Zumbi|Zombie
'''
here = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../src/main/resources/assets/kizuna/lang/')
rows = [l.split('|') for l in T.strip().splitlines()]
assert all(len(r) == 3 for r in rows), [r for r in rows if len(r) != 3]
for i, n in ((1, 'pt_br'), (2, 'en_us')): open(here + n + '.lang', 'w', encoding='utf8').write(''.join('kizuna.%s=%s\n' % (r[0], r[i]) for r in rows))
print(len(rows))
