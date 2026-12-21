"""Brazilian Portuguese (pt_br) text of the Brewer's Notebook and the demonstrations. Machine-assisted translation by the
developer's tooling: pending review by a native speaker (MODMAP.md). Keys are derived by tools/generate_book.py from
this structure exactly as for English."""
from outline import K, L

BOOK_TEXT = {
    'book.immersive_brewing.title': 'Caderno do Alquimista',
    'book.immersive_brewing.subtitle': 'Immersive Brewing',
    'book.immersive_brewing.landing': (
        "Aqui as poções são feitas à mão. O $(item)Caldeirão de Alquimia$() prepara lotes de até seis frascos, o "
        "$(item)Pilão de Boticário$() prepara reagentes, o $(item)Alambique$() purifica e recupera, e a $(item)Estante de "
        "Boticário$() guarda frascos exatos.$(br2)Comece por $(l:immersive_brewing:start/first_batch)Seu primeiro "
        "lote$(/l). O capítulo $(thing)Oficina$() abre a busca de receitas, os favoritos, o diário, o relatório de "
        "compatibilidade e a prática ao vivo. Segurando uma poção na outra mão ao abrir o caderno, você a rotula em vez disso."),
}

CATEGORIES = {
    'start': ('Primeiros passos', 'Seu primeiro lote, para que serve preparar e como funcionam este caderno e sua oficina.'),
    'stations': ('As estações', 'As quatro estações, suas partes, o que aceitam e o que produzem.'),
    'controls': ('Controles', 'Trabalhar numa estação só com mouse ou só com teclado, a câmera e como sair com segurança.'),
    'preparation': ('Preparar reagentes', 'As cinco famílias de materiais, bons pontos finais, o excesso de trabalho e os kits preparados.'),
    'brewing': ('Preparo', 'Rotas, calor, agitação, as nove famílias de reação, transferências e acabamentos.'),
    'alembic': ('O alambique', 'Purificação, frações, refrigerante e recuperação.'),
    'storage': ('Estantes e porta-lotes', 'Armazenamento exato, reservas, rótulos, porta-lotes e cargas.'),
    'quality': ('Qualidade', 'A pontuação, os graus, o que a qualidade muda e o que nunca muda.'),
    'cooperation': ('Trabalhar juntos', 'Estações compartilhadas, partes reivindicadas, o crédito e a presença.'),
    'recovery': ('Selagem e recuperação', 'Selar, retirar, quebrar uma estação, lotes de recuperação e o que significa cada recusa.'),
    'workspace': ('Oficina', 'As ferramentas ao vivo: busca de receitas, favoritos, diário, relatório de compatibilidade e prática.'),
    'world': ('Suportes, automação e mods', 'Os modos do suporte de poções, o que a automação pode fazer e o suporte a outros mods.'),
}

TITLES = {
    'start/welcome': 'Boas-vindas', 'start/first_batch': 'Seu primeiro lote', 'start/why_prepare': 'É preciso preparar?',
    'start/notebook': 'Este caderno', 'stations/kettle': 'O Caldeirão de Alquimia', 'stations/mortar': 'O Pilão de Boticário',
    'stations/alembic': 'O Alambique', 'stations/rack': 'A Estante de Boticário', 'controls/keys': 'Teclas numa estação',
    'controls/keyboard_only': 'Só com teclado', 'controls/camera': 'A câmera', 'controls/leaving': 'Sair com segurança',
    'preparation/families': 'Famílias de materiais', 'preparation/endpoints': 'Pontos finais e excesso de trabalho',
    'preparation/kits': 'Kits de reagente preparado', 'brewing/routes': 'Escolher uma rota', 'brewing/heat': 'Calor, agitação e repouso',
    'brewing/posture': 'Postura da pá', 'brewing/reactions': 'Famílias de reação', 'brewing/transfers': 'Despejar, dosar e encher',
    'brewing/finishing': 'Acabamento do recipiente', 'alembic/purification': 'Purificação', 'alembic/fractions': 'Frações e refrigerante',
    'alembic/reclamation': 'Recuperação e sal', 'storage/rack': 'A estante', 'storage/carrier': 'O porta-lotes',
    'storage/labels': 'Rótulos e identidade', 'quality/score': 'A pontuação', 'quality/effects': 'O que a qualidade muda',
    'quality/lineage': 'Linhagem e modificadores', 'cooperation/parts': 'Compartilhar uma estação', 'cooperation/attendance': 'Presença',
    'recovery/sealing': 'Selar e retirar', 'recovery/batches': 'Lotes de recuperação', 'recovery/blocked': 'Saída bloqueada e vetos',
    'recovery/troubleshooting': 'Solução de problemas', 'workspace/recipes': 'Catálogo de receitas', 'workspace/favorites': 'Favoritos',
    'workspace/journal': 'Diário', 'workspace/compatibility': 'Relatório de compatibilidade',
    'workspace/practice': 'Prática e demonstrações', 'world/stands': 'Modos do suporte de poções', 'world/automation': 'Automação',
    'world/mods': 'Outros mods',
}

PAGES = {
    'start/welcome': [
        "Este caderno é uma referência e uma bancada. Seus capítulos explicam cada estação e cada regra; o capítulo "
        "$(thing)Oficina$() abre as ferramentas ao vivo: o catálogo de receitas do servidor, seus favoritos, o diário dos seus "
        "lotes, o relatório de compatibilidade e a prática.$(br2)Nada neste livro muda o mundo: ler nunca inicia, sela nem "
        "termina um lote, e nenhuma página concede nada.",
        "$(l)Rótulos$()$(br)Segure uma poção pronta na outra mão e use o caderno: abre o editor de rótulos daquela poção em vez "
        "deste livro. O rótulo viaja com o frasco e aparece nas prateleiras da estante.$(br2)$(l)Numa estação$()$(br)Aperte "
        + K('read') + " numa vista de trabalho para ler a entrada do que está à sua frente. Se o seu lote estiver em andamento, "
        "você escolhe: selá-lo antes ou ler enquanto ele continua.",
    ],
    'start/first_batch': [
        "Um primeiro lote de Rapidez precisa de um $(item)Caldeirão de Alquimia$(), uma $(item)pá de alquimia$(), três "
        "$(item)frascos de água$(), uma $(item)verruga do Nether$(), um $(item)açúcar$() e $(item)pó de blaze$() como "
        "combustível. Não precisa de pilão: reagentes crus contam como extração 50, a poção comum.$(br2)Clique com o botão "
        "direito no caldeirão de mão vazia. A câmera fica acima dele: o recipiente no meio, o trilho de frascos na frente, a "
        "bandeja de doses e o atril de um lado, a pá do outro, o seletor do queimador e o combustível na frente.",
        "Escolha um item com a tecla da barra rápida ou a roda do mouse e clique onde ele vai: frascos no trilho, a verruga e o "
        "açúcar na bandeja, o pó na portinhola, a pá no suporte. Um clique coloca um; uma ação em lote (shift+clique, ou "
        + K('batch') + " e um clique) coloca o resto.$(br2)A pequena página no atril agora diz $(thing)Rapidez, três "
        "porções$(), a verruga e depois o açúcar, e o combustível necessário. Fantasmas mostram onde vai o que falta.",
        "Levante um frasco, leve-o sobre a abertura e clique para virá-lo. Isso inicia exatamente o lote que a página mostra, "
        "e nada é gasto antes. Despeje os outros dois (uma ação em lote despeja um de cada vez).$(br2)Gire o seletor do "
        "queimador até subirem bolhas pequenas. Vire a primeira dose do copo, pegue a pá e mexa enquanto houver pedaços "
        "boiando. Quando a superfície acalmar, adicione a próxima dose. Depois da última, abaixe o queimador, descanse a pá e "
        "deixe assentar.",
        "Quando a superfície estiver parada e pronta, use a bica: ela enche cada frasco reservado, um de cada vez, com uma "
        "porção pronta. Cada frasco leva seu grau; passe o cursor por cima para ver a duração efetiva.$(br2)Na próxima vez, "
        "prepare antes o açúcar no pilão: uma boa preparação eleva a extração acima de 50 e abre caminho para a obra-prima.",
        "Assista a um primeiro lote completo, do primeiro frasco ao último enchimento.",
    ],
    'start/why_prepare': [
        "Não. Toda receita que aceita um reagente cru continua aceitando, e um reagente cru conta como extração 50: a poção "
        "comum, nem melhor nem pior.$(br2)Preparar no $(item)Pilão de Boticário$() transforma de uma a quatro unidades em "
        "$(item)kits de reagente preparado$() com extração própria, de 0 a 100. Um bom trabalho a eleva, o excesso de "
        "trabalho a reduz. O kit continua sendo aquele reagente: um kit de açúcar só serve onde o açúcar serve.",
        "A qualidade é $(thing)(E + 3C) / 4$(): a extração conta uma vez e o controle do caldeirão, três. Então preparar bem a "
        "poção é o que mais importa, e preparar bem o reagente é como um alquimista cuidadoso chega ao grau mais alto.$(br2)"
        "Veja " + L('quality/score', 'Qualidade') + " para saber o que a pontuação muda.",
        "Da tigela ao kit e ao copo de dose.",
    ],
    'start/notebook': [
        "Os capítulos são referência: leia-os em qualquer lugar. A $(thing)Oficina$() é ao vivo: mostra o que este servidor "
        "realmente suporta, seus favoritos e seu diário, e pode selecionar ou repetir uma rota na estação em que você trabalha. "
        "O servidor confere de novo na estação toda ação produtiva; ler sozinho nunca prepara nem move nada.$(br2)Seus "
        "favoritos, diário, busca e filtros são guardados pelo servidor para você, como antes. Marcadores do Patchouli são só "
        "marcadores.",
        "Abra a página inicial da oficina: escolhas de boas-vindas e a lista fixada.",
        "$(l)Os botões Assistir$() abrem demonstrações curtas (Ponder). Elas rodam num mundinho próprio: nada numa "
        "demonstração é real, nada é gasto e nada conta como lote.$(br2)Sem o Ponder instalado os botões ficam cinza e dizem "
        "por quê; a $(l:immersive_brewing:workspace/practice)prática$(/l) dentro do jogo está sempre lá para experimentar os "
        "controles reais.",
    ],
    'stations/kettle': [
        "Prepara de um a seis frascos de um mesmo tipo como um único lote.",
        "$(l)Partes$(): o recipiente e sua tampa, o trilho de frascos (seis posições), a bandeja de doses e seus copos, o "
        "seletor do queimador e a portinhola de combustível, o suporte da pá, o carrinho da bica que corre pelo cano até cada "
        "frasco, o atril com a página da receita e o cesto de subprodutos.$(br2)$(l)Aceita$(): frascos de água e de poção de "
        "uma rota, os reagentes da rota (crus ou em kits), combustível (pó de blaze), uma pá, um lote de recuperação de um "
        "trabalho de caldeirão.",
        "$(l)Produz$(): exatamente a poção que o preparo do jogo faria, uma porção por frasco reservado, cada uma com seu grau "
        "e registro. As versões arremessáveis e persistentes e outros recipientes vêm dos próprios passos da rota.$(br2)O "
        "caldeirão não guarda água nem líquido genérico: seu conteúdo são as porções reservadas de um lote, que pertencem a "
        "esse lote até serem engarrafadas.",
    ],
    'stations/mortar': [
        "Prepara de uma a quatro unidades de um reagente por vez.",
        "$(l)Partes$(): a tigela, a mão de pilão e a raspadeira em seus suportes, a prateleira de entrada, o copo de dose na "
        "sua saliência e a prateleira de kits.$(br2)Coloque até quatro unidades de um reagente preparável na tigela, pegue a "
        "mão, pressione e moa até a textura ficar uniforme, dobre de volta com a raspadeira os pontos irregulares e raspe o "
        "resultado para o copo de dose. Cada unidade vira um $(item)kit de reagente preparado$() com a extração da tigela.",
        "Só reagentes com um perfil de preparação podem ser preparados; os outros são recusados na tigela e continuam sendo "
        "usados crus. O perfil diz a que família de material o reagente pertence, quanto trabalho precisa e onde fica seu bom "
        "ponto final. Veja " + L('preparation/families', 'Famílias de materiais') + ".",
    ],
    'stations/alembic': [
        "Purifica poções uma vez por linhagem, ou recupera as indesejadas.",
        "$(l)Partes$(): o suporte de carga e a caldeira, o encaixe de modo (purificar ou recuperar), a camisa de "
        "refrigeração e seu volante, o seletor do queimador, a braçadeira da cúpula, o condensador, o desviador de frações, a "
        "vasilha de descarte e o receptor.$(br2)$(l)A purificação$() transforma três poções idênticas em duas melhores (ou seis "
        "em quatro). $(l)A recuperação$() transforma poções indesejadas em $(item)sal alquímico gasto$() e seu vidro, sozinha.",
    ],
    'stations/rack': [
        "Seis pilhas exatas, reservas e rótulos.",
        "Cada uma das seis posições guarda uma pilha exata: a mesma poção, grau, rótulo e registro. Fantasmas de reserva "
        "guardam uma posição para um tipo de frasco, e rótulos curtos e símbolos de grau são legíveis sem cor.$(br2)Um "
        "$(item)porta-lotes$() é carregado pela estante ou a reabastece no berço da frente. Com água canalizada, a estante "
        "enche os frascos vazios das suas posições (250 mB cada) enquanto está ociosa. Veja " + L('storage/rack', 'Estantes') + ".",
    ],
    'controls/keys': [
        "Todas as teclas podem ser remapeadas em Controles, e este cartão sempre mostra a atribuição atual. Nenhuma ação "
        "exige duas teclas ao mesmo tempo.$(br2)Aponte para uma parte (ou percorra com " + K('next_target') + ") e clique nela "
        "(ou aperte " + K('activate') + "). Segure " + K('work') + " para trabalhar com a ferramenta na mão (ou deixe como "
        "alternância) e mova-a com as setas. " + K('put_down') + " larga uma ferramenta ou devolve um frasco carregado. "
        + K('effort') + " muda o esforço; " + K('posture') + " varre o fundo com a pá.",
    ],
    'controls/keyboard_only': [
        "Toda estação pode ser trabalhada sem mouse. " + K('next_target') + " e " + K('previous_target') + " percorrem as "
        "partes, primeiro as que o trabalho precisa agora; " + K('activate') + " usa a parte selecionada.$(br2)Com uma "
        "ferramenta na mão, segure " + K('work') + " e ela trabalha em passadas regulares no esforço escolhido; as setas e "
        + K('tool_forward') + "/" + K('tool_back') + " a movem. Queimadores e válvulas avançam com " + K('increase') + " e "
        + K('decrease') + ".",
        "A ação em lote " + K('batch') + " seguida de uma parte despeja, enche, coloca ou pega tudo um de cada vez. " + K('seal')
        + " sela o lote, " + K('withdraw') + " retira um intocado, " + K('drawer') + " abre a gaveta, " + K('book')
        + " a busca completa de receitas, " + K('next_station') + " vai para a próxima estação e " + K('practice')
        + " começa uma prática. " + K('inspect') + " olha mais de perto; " + K('help') + " mostra todas as teclas.",
        "Trabalho só com teclado, dicas mínimas, movimento reduzido e vista na altura dos olhos.",
    ],
    'controls/camera': [
        "Uma vista de trabalho leva a câmera dos seus olhos para um close sobre o aparelho. Seu corpo fica onde está, com seu "
        "alcance e sua vulnerabilidade; o servidor confere cada ação a partir dos seus olhos.$(br2)$(l)Estilos de câmera$() "
        "(opções do cliente): $(thing)CLOSE_UP$() desliza ao entrar e sair, $(thing)INSTANT$() corta, $(thing)EYE$() nunca "
        "move a câmera. O movimento reduzido transforma o close num corte. Onde não há espaço para um close (teto baixo, uma "
        "parede atrás) a vista trabalha a partir dos olhos e avisa; paredes nunca ficam transparentes.",
        "A câmera permanece na estação enquanto a gaveta, a busca de receitas ou este caderno estão abertos por cima, e volta "
        "à vista de trabalho quando você os fecha.$(br2)Sua vida, comida, armadura, ar e barra rápida continuam visíveis em "
        "qualquer estilo.",
    ],
    'controls/leaving': [
        "Esc, a tecla de inventário ou uma tecla de movimento de mãos vazias saem da vista de trabalho. Sair larga suas "
        "ferramentas e devolve o que você carrega; nunca sela nem cancela o lote, que continua enquanto você estiver perto."
        "$(br2)Levar dano, morrer, mudar de dimensão, sair do alcance ou desconectar também fecha a vista e larga todas as "
        "ferramentas. Perder o foco da janela solta qualquer tecla ou botão pressionado. Nada recomeça sozinho.",
    ],
    'preparation/families': [
        "Todo reagente preparável se comporta como uma de cinco famílias. A família decide como a tigela responde à mão e à "
        "raspadeira, como é um bom ponto final e o que o excesso de trabalho causa.$(br2)A família vem do perfil do reagente "
        "neste servidor, não da aparência: dois itens parecidos podem se preparar de forma diferente.",
        "As cinco famílias lado a lado, cada uma até seu ponto final e além.",
    ],
    'preparation/endpoints': [
        "Não há contagem regressiva na tigela. Assim que o material está utilizável, o copo de dose o aceita, e descansar a mão "
        "é sempre seguro.$(br2)A extração premia três coisas: alcançar o $(thing)ponto final$() do reagente (sua janela de boa "
        "textura), uma textura $(thing)uniforme$() na tigela toda e a $(thing)contenção$(): sem finos por excesso de trabalho, "
        "sem grumos na borda.",
        "$(l)O excesso de trabalho$() parece deterioração, não progresso: cristais e flocos viram pó, fibras se desfazem, "
        "material macio vira pasta que sobe pela borda, líquidos fazem espuma. Cada um custa extração.$(br2)Dobrar com a "
        "raspadeira corrige pontos irregulares e traz a pasta de volta da borda; nunca desfaz os finos.",
    ],
    'preparation/kits': [
        "Uma unidade preparada de um reagente, com sua extração.",
        "Um kit mantém a identidade do reagente original e sua extração. Funciona exatamente nas rotas em que o reagente cru "
        "funciona, e em nenhuma outra: um kit nunca substitui outro ingrediente.$(br2)Kits só empilham com kits do mesmo "
        "reagente e da mesma extração. Uma rota que precisa de uma unidade usa um kit; o copo de dose pega o melhor kit que "
        "você preparou, a menos que escolha outro.",
        "Do pilão ao kit e ao copo de dose, e a extração contra o controle do preparo.",
    ],
    'brewing/routes': [
        "Arrume frascos e reagentes no caldeirão e o atril mostra o lote que eles formam: o resultado, as porções, cada dose "
        "em ordem, o combustível e o que falta. Se várias rotas servirem, clique no livro para virar a página.$(br2)A página é "
        "uma prévia. Virar o primeiro frasco aceita exatamente a página que você leu; se os suprimentos ou a página mudaram "
        "nesse meio-tempo, a virada é recusada e nada é gasto.",
        "A busca completa (" + K('book') + " ou clique direito no atril) procura todas as rotas que este servidor suporta, "
        "arruma frascos exatos do caldeirão, do seu inventário ou de um porta-lotes selecionado, e transforma a rota escolhida "
        "na página.$(br2)Começar de uma poção que você já tem cobra só os passos restantes: de Estranha para Rapidez só precisa "
        "de açúcar.",
        "A página direta, a busca completa, suprimentos faltando, porções e começar no meio do caminho.",
        "Abra o catálogo de receitas ao vivo.",
    ],
    'brewing/heat': [
        "$(l)O calor$() tem inércia: a chama responde ao queimador na hora, o líquido acompanha devagar. Bolhas estourando na "
        "superfície mostram que está quente; uma fervura forte é demais. Cada reação tem uma faixa ideal, e reagir dentro dela "
        "dá controle térmico total.$(br2)$(l)A agitação$() incorpora cada dose; a superfície mostra pedaços não dissolvidos até "
        "terminar. Agitar demais perturba a reação, e a superfície mostra isso do seu jeito.",
        "$(l)O repouso$() faz parte do trabalho. Depois da última dose, abaixe o queimador e deixe a superfície acalmar: uma "
        "superfície assentada é o sinal de que o lote pode ser engarrafado, não um momento ocioso. Toda família se acalma em "
        "repouso, então um lote em repouso sempre fica pronto.$(br2)Problemas de calor e de agitação são separados: um erro "
        "custa uma penalidade.",
        "Inércia térmica, calor útil, agitação excessiva e por que repousar importa.",
    ],
    'brewing/posture': [
        "A pá trabalha perto da superfície por padrão. Segure o botão esquerdo enquanto mexe (ou alterne com " + K('posture')
        + ") para varrer o fundo.$(br2)Nos lotes iniciados a partir da 1.2, a postura importa onde uma família a nomeia: o "
        "sedimento pesado só sobe varrendo o fundo, os ciscos flutuantes afundam trabalhando na superfície, a espuma leve "
        "assenta com dobras lentas e profundas, e os veios grossos se incorporam melhor por baixo. As outras famílias a "
        "ignoram.",
        "Lotes iniciados antes de a postura existir mantêm suas regras originais: a postura não muda nada neles, e suas dicas "
        "dizem isso.$(br2)" + K('effort') + " escolhe passadas suaves, normais ou firmes. O esforço é um ritmo, não um bônus: o "
        "servidor mede suas passadas, e mexer mais rápido ou ter uma tela mais rápida não rende nada a mais.",
        "Trabalho na superfície e no fundo, o esforço e o equivalente no teclado.",
    ],
    'brewing/reactions': [
        "Toda rota pertence a uma família de reação (baseada em nove padrões centrais ou definida pelo servidor em "
        "datapacks). A família decide quais erros perturbam o lote e o que a superfície mostra, então o líquido diz do que "
        "precisa. Os cartões abaixo descrevem as nove principais, com o sinal a observar e o tratamento que ajuda.$(br2)"
        "São leituras do processo real: a família nunca acrescenta uma segunda pontuação.",
        "Um exemplo de cada família, seu sinal e seu tratamento.",
    ],
    'brewing/transfers': [
        "Frascos e copos de dose são carregados: levantar, levar até a abertura, virar. A virada aparece na hora, mas o jato "
        "só corre quando o servidor aceita, e uma virada recusada devolve o frasco intacto.$(br2)Despejos e enchimentos têm "
        "ritmo: uma ação em lote move os frascos um depois do outro, cada um no seu tempo. Parar uma sequência deixa onde "
        "estava tudo o que ainda não foi movido.",
        "A bica só enche frascos reservados, cada um com uma porção pronta e exatamente seus metadados. Um destino cheio pausa "
        "o enchimento; nada se perde, é sorteado de novo ou é contado duas vezes.$(br2)Dois frascos podem parecer iguais e ser "
        "poções diferentes: o caldeirão se guia pelo que cada frasco é, nunca pela cor.",
        "Pegar, alinhar, virar, fluir, parar, devolver e encher em sequência.",
    ],
    'brewing/finishing': [
        "Alguns passos só mudam o recipiente: pólvora faz uma poção arremessável, sopro do dragão uma persistente. No "
        "caldeirão isso é o $(thing)acabamento$(): encaixe o modificador, feche a tampa e espere a transformação temporizada."
        "$(br2)O acabamento não é um segundo sorteio de qualidade. Os frascos mantêm a qualidade e o registro, nenhum passo "
        "anterior é cobrado de novo e nenhuma recompensa de preparo é dada de novo.",
        "Encaixar, fechar e a mudança temporizada, sem sortear nada de novo.",
    ],
    'alembic/purification': [
        "A purificação pega três poções idênticas e faz duas melhores (seis fazem quatro). Encha a camisa com água, ponha o "
        "encaixe em purificar, despeje a carga, feche a braçadeira e ajuste o queimador e o refrigerante.$(br2)O condensado vem "
        "em três $(thing)frações$(): primeiro as $(thing)cabeças$() turvas, depois o $(thing)coração$() límpido e então as "
        "$(thing)caudas$() enevoadas. Mova o desviador para que só o coração chegue ao receptor; cabeças e caudas vão para o "
        "descarte.",
        "Uma linhagem de poção é purificada uma só vez, e a purificação eleva a qualidade só até um teto; nunca reduz uma "
        "poção que já está acima. Preparar de novo uma poção purificada mantém sua linhagem, então ela não pode ser purificada "
        "outra vez.$(br2)Até a primeira gota condensar, a carga pode ser retirada inteira; depois, a destilação está "
        "comprometida.",
        "Carga, refrigerante, cabeças, coração e caudas, o receptor e o teto.",
    ],
    'alembic/fractions': [
        "Cada fração tem aparência e som diferentes, não só a cor: as cabeças pingam de forma irregular como uma névoa turva, "
        "o coração pinga límpido e constante, as caudas vêm enevoadas e lentas. As leituras numéricas (opção do cliente) "
        "também as nomeiam.$(br2)O refrigerante decide quão limpo o vapor condensa: pouco e as frações se misturam, demais e a "
        "destilação emperra. O volante ajusta a vazão; a camisa mostra quanta água resta.",
    ],
    'alembic/reclamation': [
        "Com o encaixe em recuperar, o alambique transforma poções indesejadas em $(item)sal alquímico gasto$() e seus frascos "
        "de vidro. Precisa de combustível e trabalha sozinho, sem ninguém cuidando; ir embora não o para.$(br2)O sal tem usos "
        "pequenos: com uma bolsa de tinta faz dois corantes cinza, e com um bloco ou painel de vidro faz a versão tingida de "
        "cinza-claro. É um subproduto, não uma etapa de progressão.",
        "O que a recuperação deixa para trás.",
        "Escolher o encaixe, a carga, o trabalho sem supervisão e os resultados.",
    ],
    'storage/rack': [
        "Coloque e pegue frascos direto em cada posição; pegar em grupo recolhe todas as pilhas iguais à escolhida. Uma "
        "posição reservada mostra um filtro fantasma translúcido e só aceita aquele tipo de frasco; uma ocupada mostra o "
        "frasco real.$(br2)Uma posição nunca mistura poções diferentes: grau, rótulo e registro precisam ser exatamente "
        "iguais. Carregar ou reabastecer com um porta-lotes mostra antes a prévia de cada prateleira, destacando destinos e "
        "conflitos.",
        "Seis posições exatas, fantasmas de reserva, rótulos, carregar e descarregar.",
    ],
    'storage/carrier': [
        "Seis pilhas exatas, um espaço selecionado e uma carga com nome.",
        "Use um porta-lotes no berço da estante: ele pré-visualiza e carrega os frascos da estante, ou a reabastece a partir "
        "do porta-lotes usando os fantasmas de reserva. Seu espaço selecionado é o que você descarrega ou equipa; a tecla de "
        "equipar põe a pilha selecionada na sua mão.$(br2)Dê nome a uma carga para lembrar para que serve o porta-lotes. Com "
        "Curios instalado (e ativado), o porta-lotes também cabe no espaço do cinto. Com o Immersive Tanning, couro de "
        "amarração faz um porta-lotes com alças: outra aparência, a mesma capacidade.",
    ],
    'storage/labels': [
        "Segure uma poção pronta numa mão e use o caderno com a outra: abre o editor de rótulos exatamente daquela poção. Os "
        "rótulos aparecem nas prateleiras da estante e nas descrições.$(br2)Identidade é mais que um nome ou uma cor: a poção "
        "em si, sua qualidade e seu registro. Dois frascos idênticos na aparência podem ser diferentes, e a estante, o "
        "porta-lotes e o caldeirão os mantêm separados.",
    ],
    'quality/score': [
        "$(l)A extração$() (E) vem da preparação; um reagente cru conta 50. $(l)O controle$() (C) vem do caldeirão: calor, "
        "incorporação e assentamento. A qualidade é $(thing)(E + 3C) / 4$(), arredondada.$(br2)Graus: $(thing)Rústica$() 0-34, "
        "$(thing)Comum$() 35-69, $(thing)Fina$() 70-89, $(thing)Obra-prima$() 90-100. Símbolos de grau aparecem em frascos e "
        "prateleiras, então nenhum grau depende da cor.",
        "Entrada crua contra preparada, o controle do preparo e o que muda.",
    ],
    'quality/effects': [
        "Com qualidade 50 a poção é exatamente a comum. As durações finitas que sua política de efeitos lista escalam de 0,8x "
        "em 0 a 1,2x em 100. Beber leva até quatro ticks a mais ou a menos.$(br2)Nunca mudam: amplificadores, efeitos "
        "instantâneos, durações infinitas e pacotes mistos como o Mestre Tartaruga. Arremessáveis, nuvens persistentes e "
        "flechas com ponta seguem as mesmas regras.",
    ],
    'quality/lineage': [
        "Continuar preparando uma poção pronta (um modificador, um recipiente) mantém a menor das duas pontuações: a qualidade "
        "não pode ser lavada para cima preparando de novo. Só a purificação a eleva, uma vez por linhagem e até seu teto."
        "$(br2)Cada frasco lembra quem o preparou e, depois da purificação, quem o refinou. O registro acompanha a poção em "
        "arremessáveis, persistentes e flechas com ponta.",
    ],
    'cooperation/parts': [
        "As estações são compartilhadas parte por parte, não por pessoa. Pegar uma ferramenta ou um controle reivindica aquela "
        "parte por alguns segundos, renovados enquanto você a usa; outro jogador pode trabalhar outra parte ao mesmo tempo."
        "$(br2)Quando dois jogadores buscam a mesma parte, o servidor a dá a um deles; o outro é avisado e nada se perde.",
        "Todo mundo que faz trabalho produtivo é participante. O lote continua creditado a quem o começou; os ajudantes são "
        "registrados como assistentes.$(br2)Ler este caderno enquanto outra pessoa trabalha nunca pausa nem sela o lote dela.",
        "Dois jogadores, dois controles, uma parte disputada e crédito compartilhado.",
    ],
    'cooperation/attendance': [
        "Um lote em andamento é atendido enquanto quem o prepara ou um participante fica dentro do alcance de participantes "
        "do servidor. Se ninguém fica por dois segundos, ele se sela sozinho: o queimador apaga e as ferramentas descansam."
        "$(br2)Um lote que estava em andamento quando o chunk foi descarregado ou o servidor parou volta selado. Nada nunca "
        "avança offline. A recuperação é a exceção: funciona sem supervisão.",
    ],
    'recovery/sealing': [
        "Feche a tampa (ou aperte " + K('seal') + ") para selar um lote quando quiser. Selar apaga o queimador e descansa as "
        "ferramentas; nada muda até a tampa, a braçadeira ou a tigela serem usadas de novo, e o lote continua exatamente de "
        "onde parou.$(br2)Um lote intocado pode ser retirado com tudo devolvido: no caldeirão até entrar a primeira dose, no "
        "alambique até começar a condensação. Depois disso, o trabalho está comprometido.",
        "Sair, selar, quebrar, carregar e reinstalar um trabalho.",
    ],
    'recovery/batches': [
        "Um trabalho inteiro, para levar.",
        "Quebrar uma estação com um trabalho dentro solta um lote de recuperação com o trabalho inteiro, incluindo porções "
        "ainda não engarrafadas. Instale-o numa estação ociosa do mesmo tipo: ele entra selado, exatamente como estava.$(br2)Se "
        "faltar um mod ou pacote de dados de que o trabalho precisa, ele fica retido com um motivo em vez de ser alterado ou "
        "apagado, e volta quando os dados voltarem. Trabalhos de versões mais novas são mantidos intactos.",
    ],
    'recovery/blocked': [
        "Um receptor, bandeja ou inventário cheio pausa a entrega e guarda os resultados pendentes em recuperação em vez de "
        "largar excessos no chão: nada é apagado, sorteado de novo ou concedido duas vezes. A estação indica o espaço "
        "bloqueado; abra espaço e continue.$(br2)Um resultado pronto também pode ser recusado (vetado) por uma regra ou por "
        "outro mod. Os materiais ficam retidos com o motivo visível até serem recuperados.",
        "Um receptor cheio e um resultado recusado, resolvidos sem recomeçar.",
    ],
    'recovery/troubleshooting': [
        "$(l)\"Fora de alcance\" / \"Algo está no caminho\"$(): chegue mais perto ou libere a linha de visão; o servidor "
        "confere as duas coisas.$(br2)$(l)\"Outra pessoa está usando isso\"$(): outro jogador está com aquela parte; use outra "
        "ou espere.$(br2)$(l)\"A página mudou\"$(): os suprimentos ou a rota mudaram antes do primeiro despejo; leia a página de "
        "novo e vire de novo.",
        "$(l)\"Não pode ser usado aqui\"$(): o item não pertence a nenhuma parte desta estação, ou não agora.$(br2)$(l)\"Este "
        "servidor desativou isso\"$(): uma configuração do servidor (modo de preparo, purificação, recuperação) impede; veja "
        + L('world/stands', 'Modos do suporte de poções') + ".$(br2)$(l)\"Retido: dados faltando\"$(): falta um mod ou pacote "
        "de dados de que o trabalho precisa; o trabalho espera em segurança até ele voltar.",
        "$(l)Um lote selado$(): use a tampa, a braçadeira ou a tigela para reabri-lo.$(br2)$(l)Nada acontece ao virar$(): o "
        "jato só corre quando o servidor aceita; uma recusa diz o motivo junto ao frasco.$(br2)Para quem monta modpacks, "
        "$(thing)/immersivebrewing report$() lista exatamente o que este pacote suporta e por quê.",
    ],
    'workspace/recipes': [
        "Busque todas as rotas que este servidor suporta, com porções, custos e restos.",
        "O catálogo vem do servidor, não de palpites. Uma varredura que parou num limite diz isso; uma alternativa omitida por "
        "uma busca não é uma não suportada. Rotas contextuais aparecem quando suas entradas estão de fato na bandeja.",
    ],
    'workspace/favorites': [
        "Gerencie os favoritos: selecionar um numa estação, substituir, remover.",
        "Um favorito lembra uma rota estável, resolvida de novo pelo servidor toda vez que você a usa com o que realmente "
        "está arrumado. Uma rota que não se resolve mais é marcada como obsoleta, não trocada em silêncio.$(br2)Até dezesseis "
        "favoritos; adicionar mais um pergunta qual substituir.",
    ],
    'workspace/journal': [
        "Abra o diário: examinar um lote, selecionar sua rota numa estação ou repetir sua preparação.",
        "O diário guarda seus últimos 32 lotes com o resultado e o porquê. Examinar funciona em qualquer lugar; selecionar ou "
        "repetir uma preparação precisa da estação em que você trabalha, e o servidor confere de novo.",
    ],
    'workspace/compatibility': [
        "Abra o relatório de compatibilidade completo com o status e o motivo de cada receita.",
        "$(l)Suportada$(): preparada aqui com qualidade nos efeitos. $(l)Só metadados$(): preparada e graduada, mas os efeitos "
        "mantêm a força original. $(l)Excluída$(): desativada pelo servidor. $(l)Não suportada$(): o motivo é informado.",
    ],
    'workspace/practice': [
        "$(l)A prática$() roda numa estação real e ociosa do tipo certo com o ajuste ao vivo e as assistências aprovadas "
        "deste servidor, no seu próprio cliente: não gasta nada, não produz nada e não conta para nada. Aperte "
        + K('practice') + " numa estação ociosa ou comece uma lição pela oficina; pedidos pendentes expiram ou são "
        "cancelados sem efeitos se interrompidos, e lições concluídas oferecem dicas opcionais e nova tentativa rápida.$(br2)"
        "$(l)As demonstrações$() (os botões Assistir) só mostram; a prática é onde se experimenta.",
        "Abra as lições de prática.",
        "Primeiro lote.",
        "Acessibilidade e controles.",
    ],
    'world/stands': [
        "$(l)COEXIST$(): os suportes funcionam como sempre; uma poção graduada preparada de novo num suporte mantém a linhagem "
        "mas cai para qualidade 50, a não ser que só mude o recipiente.$(br2)$(l)REPLACE_COVERED$(): um suporte com apenas "
        "transformações que o caldeirão cobre não inicia; os modificadores ficam no suporte, a menos que o servidor diga outra "
        "coisa.$(br2)$(l)DISABLED$(): nada de trabalhos novos; os selados ainda podem ser retomados.",
        "O que cada modo faz num suporte (a demonstração nunca muda a configuração deste servidor).",
    ],
    'world/automation': [
        "Funis e canos podem inserir frascos e reagentes por cima enquanto a estação está ociosa (o pilão também pelos "
        "lados), combustível pelos lados a qualquer hora, e retirar por baixo o resultado pronto e não reservado. Os materiais "
        "de um trabalho nunca são acessíveis.$(br2)Canos de água enchem os frascos vazios de uma estante ociosa. O caldeirão "
        "não é um tanque de fluidos: não guarda água nem expõe o conteúdo das poções.",
        "Suprimentos em repouso, combustível, retirada do resultado e enchimento de água na estante.",
    ],
    'world/mods': [
        "Poções de outros mods são preparadas no caldeirão quando suas receitas estão registradas no registro de preparo; "
        "cada rota é reproduzida por ele antes de ser oferecida. O suporte opcional integrado cobre 35 módulos de mods de "
        "poções com chaves por mod na configuração que preservam datapacks do usuário, e servidores podem mapear reagentes "
        "extras na configuração.$(br2)Curios adiciona um espaço de cinto para o porta-lotes, o painel de inspeção integrado "
        "cede lugar automaticamente a Jade, The One Probe e WTHIT, e os mods irmãos acrescentam forja da pá de ferro, "
        "porta-lotes com alças e encantamento de pás.",
        "Conteúdo de mods opcionais, mostrado só quando instalado.",
    ],
}

CARD_TEXT = {
    'book.immersive_brewing.card.unavailable': 'Não foi possível desenhar este cartão; o resto da entrada continua valendo.',
    'book.immersive_brewing.card.live': 'Ao vivo: dados deste servidor',
    'book.immersive_brewing.card.example': 'Exemplo: o servidor ainda não enviou seus dados',
    'book.immersive_brewing.card.keys': 'Teclas atuais',
    'book.immersive_brewing.card.quality': 'Qualidade neste servidor',
    'book.immersive_brewing.card.quality.formula': 'Q = (E + 3C) / 4',
    'book.immersive_brewing.card.quality.grades': 'Rústica 0-34 · Comum 35-69 · Fina 70-89 · Obra-prima 90-100',
    'book.immersive_brewing.card.quality.duration': 'Durações: x%s em 0, x%s em 100',
    'book.immersive_brewing.card.quality.drink': 'Muda o tempo de beber: %s',
    'book.immersive_brewing.card.yes': 'sim',
    'book.immersive_brewing.card.no': 'não',
    'book.immersive_brewing.card.alembic': 'Purificação neste servidor',
    'book.immersive_brewing.card.alembic.allowed': 'Purificação permitida: %s',
    'book.immersive_brewing.card.alembic.cap': 'Eleva a qualidade até: %s',
    'book.immersive_brewing.card.alembic.times': 'Vezes por linhagem de poção: %s',
    'book.immersive_brewing.card.alembic.reclaim': 'Recuperação permitida: %s',
    'book.immersive_brewing.card.attendance': 'Presença neste servidor',
    'book.immersive_brewing.card.attendance.range': 'Alcance de participantes: %s blocos',
    'book.immersive_brewing.card.attendance.station': 'Alcance da estação: %s blocos',
    'book.immersive_brewing.card.mode': 'O suporte de poções deste servidor',
    'book.immersive_brewing.card.mode.modifiers': 'Modificadores passam ao caldeirão: %s',
    'book.immersive_brewing.card.mods': 'Instalado aqui',
    'book.immersive_brewing.card.mods.none': 'Nenhum mod de poções opcional instalado.',
    'book.immersive_brewing.card.catalog': 'Catálogo neste servidor',
    'book.immersive_brewing.card.catalog.syncing': 'Aguardando o catálogo do servidor...',
    'book.immersive_brewing.card.catalog.counts': 'Suportadas %s · Só metadados %s · Excluídas %s · Não suportadas %s',
    'book.immersive_brewing.card.catalog.arrow': 'Aviso: há um conflito de receitas de flechas com ponta.',
    'book.immersive_brewing.card.favorites': 'Seus favoritos',
    'book.immersive_brewing.card.favorites.none': 'Ainda não há favoritos. Marque uma rota com estrela na busca de receitas.',
    'book.immersive_brewing.card.favorites.count': '%s de %s',
    'book.immersive_brewing.card.journal': 'Seu último lote',
    'book.immersive_brewing.card.journal.none': 'Nenhum lote registrado ainda.',
    'book.immersive_brewing.card.journal.recent': 'Recentes: %s lotes',
    'book.immersive_brewing.card.pinned': 'Lista fixada',
    'book.immersive_brewing.card.pinned.none': 'Nada fixado. Fixe uma rota na busca de receitas para ver sua lista aqui e na tela.',
    'book.immersive_brewing.card.compatibility': 'Relatório de suporte',
    'book.immersive_brewing.card.route': 'Esta rota aqui',
    'book.immersive_brewing.card.route.unknown': 'Este servidor não oferece essa rota, ou ainda não enviou seu catálogo.',
    'book.immersive_brewing.card.route.supported': 'Suportada: %s rotas a produzem',
    'book.immersive_brewing.card.family': 'Família',
    'book.immersive_brewing.card.family.examples': 'Neste servidor: %s',
    'book.immersive_brewing.card.family.examples.none': 'Nenhum reagente deste servidor se prepara assim.',
    'book.immersive_brewing.card.reaction.cue': 'Sinal:',
    'book.immersive_brewing.card.reaction.treat': 'Tratamento:',
    'book.immersive_brewing.card.reaction.posture': 'Postura:',
    'book.immersive_brewing.ponder.from_notebook': 'Aberta pelo Caderno do Alquimista',
    'book.immersive_brewing.watch': 'Assistir: %s',
    'book.immersive_brewing.watch.tooltip': 'Abre a demonstração. Ela roda num mundinho próprio e não muda nada.',
    'book.immersive_brewing.watch.unavailable': 'As demonstrações precisam do Ponder (vem com o Create, ou separado). A prática está sempre disponível.',
    'book.immersive_brewing.watch.missing': 'Demonstração desconhecida: %s',
    'book.immersive_brewing.workspace': 'Abrir na oficina',
    'book.immersive_brewing.workspace.tooltip': 'A tela ao vivo do caderno. Ações produtivas são conferidas de novo na estação.',
    'notebook.immersive_brewing.reference': 'Referência',
    'notebook.immersive_brewing.reference.tooltip': 'Voltar aos capítulos do caderno.',
    'notebook.immersive_brewing.read.prompt': 'Seu lote está em andamento. Ler o caderno:',
    'notebook.immersive_brewing.read.seal': '[1] Selar e ler',
    'notebook.immersive_brewing.read.continue': '[2] Ler enquanto continua',
    'notebook.immersive_brewing.read.cancel': '[Esc] Ficar na estação',
    'notebook.immersive_brewing.read.working': 'O lote em %s continua em andamento; suas ferramentas foram largadas.',
    'notebook.immersive_brewing.read.returned': 'De volta à estação; nada recomeçou sozinho.',
}

FAMILY_TEXT = {
    'crystalline': ('Cristalina', 'Pressione para fraturar os grãos e depois moa por igual. Os pedaços encolhem e perdem o brilho ao quebrar.',
                    'Demais: um pó brilhante (finos) assenta na tigela.'),
    'fibrous': ('Fibrosa', 'Moa para encurtar os fios; pressionar faz pouco. Dobre de volta da borda os fios embolados.',
                'Demais: os fios viram papa; descuidados: embolam na borda.'),
    'soft': ('Macia', 'Pressione para comprimir e moa até virar polpa. Desça com a raspadeira a pasta da borda.',
             'Demais: a pasta sobe pela borda e empelota.'),
    'brittle': ('Quebradiça', 'Pressões leves quebram rápido os flocos finos; moa com delicadeza.',
                'Demais: os flocos viram pó muito depressa.'),
    'liquid': ('Líquida', 'Dobre em vez de pressionar: os veios se misturam conforme você trabalha.',
               'Demais: a superfície espuma.'),
}

REACTION_TEXT = {
    'generic': ('Genérica', 'A superfície mostra só o calor, os pedaços não dissolvidos e a calma.', 'Aqueça, mexa até dissolver, deixe repousar.', ''),
    'light_foam': ('Espuma leve', 'Sobe uma espuma fina quando se mexe com vivacidade demais.', 'Dobre com suavidade; ir mais devagar deixa a camada assentar.',
                   'Dobras lentas e profundas assentam a espuma.'),
    'dense_sediment': ('Sedimento denso', 'O material pesado assenta enquanto o líquido está parado.',
                       'Passadas amplas o levantam; em repouso ele assenta de forma limpa.', 'Varra o fundo para levantá-lo.'),
    'delicate_shimmer': ('Brilho delicado', 'Um brilho frágil se quebra quando se mexe com força.', 'Dobrar com paciência e cuidado o preserva.', ''),
    'magma_streaks': ('Veios de magma', 'As fitas grossas só amolecem quando está quente.', 'Aqueça e depois incorpore os veios dobrando.',
                      'Eles se incorporam melhor por baixo.'),
    'suspended_bubbles': ('Bolhas suspensas', 'Agitar sem controle prende gás no líquido.', 'Um movimento calmo o libera; o repouso o solta devagar.', ''),
    'dark_whorls': ('Redemoinhos escuros', 'Cada dose deixa fitas escuras.', 'Misturar as dispersa; um repouso tranquilo as clareia devagar.', ''),
    'aligning_glints': ('Lampejos que se alinham', 'Os grãos precisam de mistura para dissolver.',
                        'Misture até dissolver e deixe os lampejos se alinharem em repouso; mexer os espalha de novo.', ''),
    'floating_motes': ('Ciscos flutuantes', 'Os ciscos ficam por cima do líquido.', 'Passadas suaves e amplas os afundam; a turbulência os joga para fora.',
                       'Trabalhe-os na superfície.'),
}

LESSONS = {
    'first_brew': 'Primeiro lote', 'choosing_route': 'Escolher uma rota', 'prepared_reagents': 'Reagentes preparados',
    'preparation_materials': 'Os cinco materiais', 'heat_and_settling': 'Calor e assentamento',
    'reaction_families': 'As nove famílias de reação', 'paddle_posture': 'Postura da pá',
    'controlled_transfers': 'Transferências controladas', 'container_finishing': 'Acabamento do recipiente', 'purification': 'Purificação',
    'reclamation': 'Recuperação', 'rack_and_carrier': 'Estante e porta-lotes', 'quality_in_practice': 'Qualidade na prática',
    'cooperative_brewing': 'Preparo cooperativo', 'seal_and_recover': 'Selar e recuperar',
    'blocked_output': 'Saída bloqueada e vetos', 'stand_modes': 'Modos do suporte de poções', 'automation': 'Automação',
    'optional_integrations': 'Integrações opcionais', 'access_and_controls': 'Acessibilidade e controles',
}

PONDER_TOPICS = {
    'brewing': ('Preparo', 'O caldeirão: rotas, calor, agitação, transferências e acabamentos'),
    'preparation': ('Preparar reagentes', 'O pilão, suas cinco famílias de materiais e os kits preparados'),
    'distillation': ('O alambique', 'Purificação e recuperação'),
    'storage': ('Estantes e porta-lotes', 'Armazenamento exato, reservas e transporte'),
    'workshop': ('A oficina', 'Qualidade, cooperação, recuperação, suportes, automação e acessibilidade'),
}

PONDER = {
    'first_brew': ('Seu primeiro lote', [
        "Arrume os suprimentos: três frascos de água no trilho, a verruga e o açúcar na bandeja, pó de blaze na portinhola e uma pá no suporte.",
        "O atril mostra o lote que eles formam. Virar o primeiro frasco inicia exatamente esse lote; nada é gasto antes.",
        "Aqueça o líquido com o queimador até subirem bolhas pequenas.",
        "Vire a primeira dose e mexa enquanto ainda houver pedaços boiando.",
        "Quando a superfície acalmar, adicione a próxima dose e mexa de novo.",
        "Abaixe o queimador e deixe repousar: uma superfície assentada é o sinal para engarrafar.",
        "A bica enche cada frasco reservado com uma porção pronta.",
        "As esperas são encurtadas nesta demonstração.",
    ]),
    'choosing_route': ('Escolher uma rota', [
        "O atril mostra o que os suprimentos arrumados fazem: resultado, porções, cada dose e o combustível.",
        "O que falta aparece como um fantasma suave onde deve ir.",
        "Quando várias rotas servem, vire a página. Só a página que você leu é aceita quando o primeiro frasco vira.",
        "Se os suprimentos mudarem antes do primeiro despejo, a virada é recusada e nada é gasto.",
        "A busca completa encontra todas as rotas do servidor e transforma a escolhida na página.",
        "Começar de Poções Estranhas cobra só o passo restante: aqui, só o açúcar.",
    ]),
    'prepared_reagents': ('Reagentes preparados', [
        "Coloque até quatro unidades de um reagente preparável na tigela.",
        "Trabalhe com a mão até a textura ficar uniforme e raspe o resultado para o copo de dose.",
        "Cada unidade vira um kit de reagente preparado com a extração da tigela.",
        "O kit continua sendo aquele reagente: só é preparado onde o reagente cru seria.",
        "A extração conta uma vez na qualidade e o controle do caldeirão três: preparar bem a poção é o que mais importa.",
    ]),
    'preparation_materials': ('Os cinco materiais', [
        "Cristalina: pressione para fraturar e depois moa por igual. Com excesso de trabalho vira um pó brilhante.",
        "Fibrosa: moa para encurtar os fios e dobre de volta da borda os embolados.",
        "Macia: pressione e moa até virar polpa; desça a pasta da borda.",
        "Quebradiça: pressões leves quebram rápido os flocos. Com excesso de trabalho viram pó.",
        "Líquida: dobre em vez de pressionar. Com excesso de trabalho espuma.",
        "A família de cada reagente vem do perfil dele no servidor, não da aparência.",
    ]),
    'heat_and_settling': ('Calor e assentamento', [
        "A chama responde ao queimador na hora; o líquido aquece devagar.",
        "Bolhas pequenas estourando na superfície: o líquido está quente o bastante.",
        "Uma fervura forte é calor demais. A superfície mostra o problema.",
        "Mexer demais também perturba a reação, do seu jeito.",
        "Repousar deixa a superfície assentar. Uma superfície assentada é um estado de trabalho, não tempo ocioso.",
    ]),
    'reaction_families': ('As nove famílias de reação', [
        "Genérica: aquecer, dissolver, repousar. Nenhum sinal especial.",
        "Espuma leve: mexer com vivacidade levanta espuma; dobrar com suavidade a assenta.",
        "Sedimento denso: assenta parado; varra o fundo para levantá-lo.",
        "Brilho delicado: mexer forte o quebra; dobre com paciência.",
        "Veios de magma: aqueça primeiro e depois incorpore por baixo.",
        "Bolhas suspensas: agitar sem controle prende gás; movimento calmo o libera.",
        "Redemoinhos escuros: misturar dispersa as fitas escuras que cada dose deixa.",
        "Lampejos que se alinham: misture até dissolver e deixe alinharem em repouso.",
        "Ciscos flutuantes: afunde-os com passadas suaves e amplas na superfície.",
        "Toda família se acalma em repouso, então um lote em repouso sempre fica pronto.",
    ]),
    'paddle_posture': ('Postura da pá', [
        "A pá trabalha perto da superfície por padrão.",
        "Segure o botão, ou alterne a postura, para varrer o fundo.",
        "O sedimento pesado só sobe quando o fundo é varrido.",
        "O esforço define o ritmo: suave, normal ou firme. Mexer mais rápido não rende nada a mais.",
        "No teclado, segure Trabalhar e a pá faz passadas regulares sozinha.",
    ]),
    'controlled_transfers': ('Transferências controladas', [
        "Levante um frasco, leve-o sobre a abertura e vire-o.",
        "O jato só corre quando o servidor aceita a virada.",
        "Uma virada recusada devolve o frasco intacto: nada foi despejado.",
        "Uma ação em lote move os frascos um depois do outro, cada um no seu tempo.",
        "Parar uma sequência deixa onde estava cada frasco ainda não movido.",
        "A bica enche os frascos reservados um de cada vez, uma porção pronta cada.",
    ]),
    'container_finishing': ('Acabamento do recipiente', [
        "Um lote pronto pode mudar de recipiente: pólvora para arremessável, sopro do dragão para persistente.",
        "Encaixe o modificador e feche a tampa.",
        "A mudança leva um tempo fixo. Não é um segundo sorteio de qualidade.",
        "Os frascos mantêm a qualidade e o registro; nada anterior é cobrado de novo.",
    ]),
    'purification': ('Purificação', [
        "Encha a camisa com água, ponha o encaixe em purificar, despeje três poções idênticas e feche a braçadeira.",
        "Ajuste o queimador e o refrigerante. O vapor condensa na primeira fração: as cabeças turvas.",
        "As cabeças vão para o descarte. Mova o desviador para o receptor quando as gotas saírem límpidas.",
        "O coração límpido é recolhido: duas poções melhores a partir de três.",
        "As caudas vêm enevoadas: desvie-as para o descarte de novo.",
        "Uma linhagem de poção é purificada uma vez, e só até o teto. Uma poção melhor nunca é rebaixada.",
        "A destilação é encurtada nesta demonstração.",
    ]),
    'reclamation': ('Recuperação', [
        "Ponha o encaixe em recuperar e carregue as poções indesejadas com combustível.",
        "Ele trabalha sozinho: ninguém precisa cuidar dele.",
        "Deixa sal alquímico gasto e os frascos de vidro.",
        "O sal faz corante cinza com uma bolsa de tinta, ou vidro tingido cinza-claro com vidro.",
    ]),
    'rack_and_carrier': ('Estante e porta-lotes', [
        "Cada uma das seis posições guarda uma pilha exata: a mesma poção, grau, rótulo e registro.",
        "Uma posição reservada mostra uma pequena etiqueta fantasma e só aceita aquele tipo de frasco.",
        "Rótulos curtos e símbolos de grau são legíveis sem cor.",
        "Um porta-lotes no berço carrega os frascos da estante.",
        "Ou reabastece a estante a partir do porta-lotes, usando os fantasmas de reserva.",
    ]),
    'quality_in_practice': ('Qualidade na prática', [
        "A qualidade é (E + 3C) / 4: a extração conta uma vez, o controle do caldeirão três.",
        "Um reagente cru conta como extração 50: a poção comum.",
        "Um kit bem preparado eleva a extração; preparar com cuidado eleva o controle.",
        "Com qualidade 50 a poção é exatamente a comum. As durações escalam de 0,8x a 1,2x.",
        "Amplificadores, efeitos instantâneos e pacotes mistos nunca mudam.",
    ]),
    'cooperative_brewing': ('Preparo cooperativo', [
        "Dois alquimistas podem dividir uma estação: um mexe, o outro cuida do queimador.",
        "Cada parte é reivindicada por quem a usa, por alguns segundos de cada vez.",
        "Tentar pegar uma parte que outro está usando é recusado, e nada se perde.",
        "Todo mundo que trabalha é participante; o lote continua creditado a quem o começou.",
    ]),
    'seal_and_recover': ('Selar e recuperar', [
        "Feche a tampa para selar um lote: o queimador apaga e as ferramentas descansam.",
        "Ao ir embora, ele se sela sozinho depois de um momento; nada avança offline.",
        "Quebrar a estação solta um lote de recuperação com o trabalho inteiro dentro.",
        "Instale-o numa estação ociosa do mesmo tipo: ele entra selado, exatamente como estava.",
        "Abra a tampa para continuar de onde parou.",
    ]),
    'blocked_output': ('Saída bloqueada e vetos', [
        "Um receptor cheio pausa a entrega. Nada se perde nem é sorteado de novo.",
        "Abra espaço e a entrega continua.",
        "Um resultado recusado retém os materiais em vez de consumi-los.",
        "O motivo aparece na estação; o lote pode ser recuperado.",
    ]),
    'stand_modes': ('Modos do suporte de poções', [
        "COEXIST: o suporte de poções funciona ao lado do caldeirão.",
        "Uma poção graduada preparada de novo num suporte cai para qualidade 50, a não ser que só mude o recipiente.",
        "REPLACE_COVERED: um suporte com só transformações cobertas não inicia.",
        "DISABLED: nada de trabalhos novos; os selados ainda podem ser retomados.",
        "Esta demonstração só mostra os modos. Nunca muda a configuração do servidor.",
    ]),
    'automation': ('Automação', [
        "Funis podem inserir frascos e reagentes por cima enquanto a estação está ociosa.",
        "O combustível entra pelos lados a qualquer hora.",
        "O resultado pronto e não reservado pode ser retirado por baixo. Os materiais de um trabalho nunca são acessíveis.",
        "Água canalizada para uma estante ociosa enche seus frascos vazios, 250 mB cada.",
        "O caldeirão não é um tanque: não guarda água nem expõe o conteúdo das poções.",
    ]),
    'optional_integrations': ('Integrações opcionais', [
        "Poções de outros mods são preparadas aqui quando suas receitas estão registradas no registro de preparo.",
        "Cada rota é reproduzida pelo registro antes de ser oferecida.",
        "O suporte a Apothecary, Potions Potions And More Potions, PotionsMaster e RPG Potions só carrega com eles.",
        "O relatório de compatibilidade do caderno mostra o que este servidor suporta e por quê.",
    ]),
    'access_and_controls': ('Acessibilidade e controles', [
        "Toda estação pode ser trabalhada só com o teclado: percorra as partes e use a selecionada.",
        "Segure Trabalhar e a ferramenta faz passadas regulares; as setas a movem.",
        "As dicas podem ser mínimas, guiadas ou detalhadas. As mínimas ainda mostram recusas e problemas.",
        "O movimento reduzido faz a câmera cortar; o estilo na altura dos olhos nunca a move.",
        "Sair larga suas ferramentas. Nada recomeça sozinho.",
    ]),
}
