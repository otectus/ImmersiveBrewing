"""Spanish (es_es) text of the Brewer's Notebook and the demonstrations. Machine-assisted translation by the developer's
tooling: pending review by a native speaker (MODMAP.md). Keys are derived by tools/generate_book.py from this
structure exactly as for English."""
from outline import K, L

BOOK_TEXT = {
    'book.immersive_brewing.title': 'Cuaderno del alquimista',
    'book.immersive_brewing.subtitle': 'Immersive Brewing',
    'book.immersive_brewing.landing': (
        "Aquí las pociones se hacen a mano. El $(item)caldero de alquimia$() elabora lotes de hasta seis botellas, el "
        "$(item)mortero de boticario$() prepara reactivos, el $(item)alambique$() purifica y recupera, y la $(item)estantería "
        "de boticario$() guarda botellas exactas.$(br2)Empieza por $(l:immersive_brewing:start/first_batch)Tu primer "
        "lote$(/l). El capítulo $(thing)Taller$() abre la búsqueda de recetas, los favoritos, el diario, el informe de "
        "compatibilidad y la práctica en vivo. Si sostienes una poción en la otra mano al abrir el cuaderno, en su lugar la "
        "etiquetas."),
}

CATEGORIES = {
    'start': ('Primeros pasos', 'Tu primer lote, para qué sirve preparar y cómo funcionan este cuaderno y su taller.'),
    'stations': ('Las estaciones', 'Las cuatro estaciones, sus partes, lo que aceptan y lo que producen.'),
    'controls': ('Controles', 'Trabajar en una estación solo con ratón o con teclado, la cámara y cómo salir con seguridad.'),
    'preparation': ('Preparar reactivos', 'Las cinco familias de materiales, buenos puntos finales, el sobretrabajo y los kits preparados.'),
    'brewing': ('Elaboración', 'Rutas, calor, agitación, las nueve familias de reacción, trasvases y acabados.'),
    'alembic': ('El alambique', 'Purificación, fracciones, refrigerante y recuperación.'),
    'storage': ('Estanterías y portalotes', 'Almacenaje exacto, reservas, etiquetas, portalotes y cargas.'),
    'quality': ('Calidad', 'La puntuación, los grados, lo que cambia la calidad y lo que nunca cambia.'),
    'cooperation': ('Trabajar juntos', 'Estaciones compartidas, partes reclamadas, el mérito y la asistencia.'),
    'recovery': ('Sellado y recuperación', 'Sellar, retirar, romper una estación, lotes de recuperación y qué significa cada rechazo.'),
    'workspace': ('Taller', 'Las herramientas en vivo: búsqueda de recetas, favoritos, diario, informe de compatibilidad y práctica.'),
    'world': ('Soportes, automatización y mods', 'Los modos del soporte para pociones, lo que puede hacer la automatización y el soporte de otros mods.'),
}

TITLES = {
    'start/welcome': 'Bienvenida',
    'start/first_batch': 'Tu primer lote',
    'start/why_prepare': '¿Hace falta preparar?',
    'start/notebook': 'Este cuaderno',
    'stations/kettle': 'El caldero de alquimia',
    'stations/mortar': 'El mortero de boticario',
    'stations/alembic': 'El alambique',
    'stations/rack': 'La estantería de boticario',
    'controls/keys': 'Teclas en una estación',
    'controls/keyboard_only': 'Solo con teclado',
    'controls/camera': 'La cámara',
    'controls/leaving': 'Salir con seguridad',
    'preparation/families': 'Familias de materiales',
    'preparation/endpoints': 'Puntos finales y sobretrabajo',
    'preparation/kits': 'Kits de reactivo preparado',
    'brewing/routes': 'Elegir una ruta',
    'brewing/heat': 'Calor, agitación y reposo',
    'brewing/posture': 'Postura de la pala',
    'brewing/reactions': 'Familias de reacción',
    'brewing/transfers': 'Verter, dosificar y llenar',
    'brewing/finishing': 'Acabado del recipiente',
    'alembic/purification': 'Purificación',
    'alembic/fractions': 'Fracciones y refrigerante',
    'alembic/reclamation': 'Recuperación y sal',
    'storage/rack': 'La estantería',
    'storage/carrier': 'El portalotes',
    'storage/labels': 'Etiquetas e identidad',
    'quality/score': 'La puntuación',
    'quality/effects': 'Lo que cambia la calidad',
    'quality/lineage': 'Linaje y modificadores',
    'cooperation/parts': 'Compartir una estación',
    'cooperation/attendance': 'Asistencia',
    'recovery/sealing': 'Sellar y retirar',
    'recovery/batches': 'Lotes de recuperación',
    'recovery/blocked': 'Salida bloqueada y vetos',
    'recovery/troubleshooting': 'Solución de problemas',
    'workspace/recipes': 'Catálogo de recetas',
    'workspace/favorites': 'Favoritos',
    'workspace/journal': 'Diario',
    'workspace/compatibility': 'Informe de compatibilidad',
    'workspace/practice': 'Práctica y demostraciones',
    'world/stands': 'Modos del soporte para pociones',
    'world/automation': 'Automatización',
    'world/mods': 'Otros mods',
}

PAGES = {
    'start/welcome': [
        "Este cuaderno es una referencia y un banco de trabajo. Sus capítulos explican cada estación y cada regla; el capítulo "
        "$(thing)Taller$() abre las herramientas en vivo: el catálogo de recetas del servidor, tus favoritos, el diario de tus "
        "lotes, el informe de compatibilidad y la práctica.$(br2)Nada en este libro cambia el mundo: leer nunca inicia, sella "
        "ni termina un lote, y ninguna página otorga nada.",
        "$(l)Etiquetas$()$(br)Sostén una poción terminada en la otra mano y usa el cuaderno: se abre el editor de etiquetas de "
        "esa poción en lugar de este libro. La etiqueta viaja con la botella y aparece en las baldas de la estantería.$(br2)"
        "$(l)En una estación$()$(br)Pulsa " + K('read') + " en una vista de trabajo para leer la entrada de lo que tienes "
        "delante. Si tu lote está en marcha eliges: sellarlo antes o leer mientras sigue.",
    ],
    'start/first_batch': [
        "Un primer lote de Rapidez necesita un $(item)caldero de alquimia$(), una $(item)pala de alquimia$(), tres "
        "$(item)botellas de agua$(), una $(item)verruga del Nether$(), un $(item)azúcar$() y $(item)polvo de blaze$() como "
        "combustible. No hace falta el mortero: los reactivos crudos cuentan como extracción 50, la poción corriente.$(br2)"
        "Haz clic derecho en el caldero con la mano vacía. La cámara se sitúa encima: el recipiente en el centro, el riel de "
        "botellas delante, la bandeja de dosis y el atril a un lado, la pala al otro, el dial del quemador y el combustible "
        "delante.",
        "Elige un objeto con su tecla de la barra rápida o la rueda del ratón y haz clic donde va: botellas en el riel, la "
        "verruga y el azúcar en la bandeja, el polvo en la portezuela, la pala en su soporte. Un clic coloca uno; una acción de "
        "lote (mayús+clic, o " + K('batch') + " y un clic) coloca el resto.$(br2)La pequeña página del atril dice ahora "
        "$(thing)Rapidez, tres raciones$(), la verruga y luego el azúcar, y el combustible que hace falta. Unos fantasmas "
        "muestran dónde va lo que falta.",
        "Levanta una botella, llévala sobre la abertura y haz clic para volcarla. Eso inicia exactamente el lote que muestra "
        "la página, y antes no se gasta nada. Vierte las otras dos (una acción de lote las vierte por turno).$(br2)Gira el "
        "dial del quemador hasta que suban burbujas pequeñas. Vuelca la primera dosis de su taza, toma la pala y remueve "
        "mientras floten trozos. Cuando la superficie se calme, añade la siguiente dosis. Tras la última, baja el quemador, "
        "deja la pala y deja reposar.",
        "Cuando la superficie esté quieta y lista, usa el caño: llena cada botella reservada por turno con una ración "
        "terminada. Cada botella lleva su grado; pasa el cursor por encima para ver su duración efectiva.$(br2)La próxima "
        "vez, prepara antes el azúcar en el mortero: una buena preparación sube la extracción por encima de 50 y abre el "
        "camino a la obra maestra.",
        "Mira un primer lote completo, de la primera botella al último llenado.",
    ],
    'start/why_prepare': [
        "No. Toda receta que acepta un reactivo crudo lo sigue aceptando, y un reactivo crudo cuenta como extracción 50: la "
        "poción corriente, ni mejor ni peor.$(br2)Preparar en el $(item)mortero de boticario$() convierte de una a cuatro "
        "unidades en $(item)kits de reactivo preparado$() con su propia extracción, de 0 a 100. El buen trabajo la sube y el "
        "sobretrabajo la baja. El kit sigue siendo ese reactivo: un kit de azúcar solo sirve donde sirve el azúcar.",
        "La calidad es $(thing)(E + 3C) / 4$(): la extracción cuenta una vez y el control del caldero, tres. Así que elaborar "
        "bien es lo que más importa, y preparar bien es como un alquimista cuidadoso alcanza el grado más alto.$(br2)Consulta "
        + L('quality/score', 'Calidad') + " para ver lo que cambia la puntuación.",
        "Del cuenco al kit y a la taza de dosis.",
    ],
    'start/notebook': [
        "Los capítulos son referencia: léelos en cualquier parte. El $(thing)Taller$() está en vivo: muestra lo que este "
        "servidor admite de verdad, tus favoritos y tu diario, y puede seleccionar o repetir una ruta en la estación en la que "
        "trabajas. El servidor vuelve a comprobar en la estación toda acción productiva; leer por sí solo nunca prepara ni "
        "mueve nada.$(br2)Tus favoritos, diario, búsqueda y filtros los guarda el servidor por ti, como antes. Los marcadores "
        "de Patchouli son solo marcadores.",
        "Abre la página de inicio del taller: opciones de bienvenida y la lista fijada.",
        "$(l)Los botones Ver$() abren demostraciones breves (Ponder). Se reproducen en su propio mundito: nada en una "
        "demostración es real, nada se gasta y nada cuenta como lote.$(br2)Sin Ponder instalado los botones aparecen grises y "
        "dicen por qué; la $(l:immersive_brewing:workspace/practice)práctica$(/l) dentro del juego siempre está ahí para "
        "probar los controles reales.",
    ],
    'stations/kettle': [
        "Elabora de una a seis botellas de un mismo tipo como un solo lote.",
        "$(l)Partes$(): el recipiente y su tapa, el riel de botellas (seis posiciones), la bandeja de dosis y sus tazas, el "
        "dial del quemador y la portezuela del combustible, el soporte de la pala, el carro del caño que recorre su tubo hasta "
        "cada botella, el atril con la página de la receta y la cesta de subproductos.$(br2)$(l)Acepta$(): botellas de agua y "
        "de poción de una ruta, los reactivos de la ruta (crudos o en kits), combustible (polvo de blaze), una pala, un lote de "
        "recuperación de un trabajo de caldero.",
        "$(l)Produce$(): exactamente la poción que daría la elaboración del juego, una ración por botella reservada, cada una "
        "con su grado y su registro. Las versiones arrojadizas y persistentes y otros recipientes salen de los pasos de la "
        "propia ruta.$(br2)El caldero no guarda agua ni ningún líquido genérico: su contenido son las raciones reservadas de "
        "un lote, que pertenecen a ese lote hasta embotellarse.",
    ],
    'stations/mortar': [
        "Prepara de una a cuatro unidades de un reactivo a la vez.",
        "$(l)Partes$(): el cuenco, la mano de mortero y la rasqueta en sus soportes, la balda de entrada, la taza de dosis en su "
        "repisa y la balda de kits.$(br2)Pon hasta cuatro unidades de un reactivo preparable en el cuenco, toma la mano, "
        "presiona y muele hasta que la textura sea uniforme, devuelve con la rasqueta las zonas irregulares y raspa el "
        "resultado a la taza de dosis. Cada unidad se convierte en un $(item)kit de reactivo preparado$() con la extracción "
        "del cuenco.",
        "Solo se pueden preparar los reactivos con un perfil de preparación; los demás se rechazan en el cuenco y se siguen "
        "usando crudos. El perfil dice a qué familia de material pertenece el reactivo, cuánto trabajo necesita y dónde está su "
        "buen punto final. Consulta " + L('preparation/families', 'Familias de materiales') + ".",
    ],
    'stations/alembic': [
        "Purifica pociones una vez por linaje, o recupera las que no quieres.",
        "$(l)Partes$(): el soporte de carga y la caldera, el accesorio de modo (purificar o recuperar), la camisa de "
        "refrigeración y su volante, el dial del quemador, la abrazadera de la cúpula, el condensador, el desviador de "
        "fracciones, la vasija de desecho y el receptor.$(br2)$(l)La purificación$() convierte tres pociones idénticas en dos "
        "mejores (o seis en cuatro). $(l)La recuperación$() convierte pociones no deseadas en $(item)sal alquímica gastada$() "
        "y su vidrio, por sí sola.",
    ],
    'stations/rack': [
        "Seis pilas exactas, reservas y etiquetas.",
        "Cada una de las seis posiciones guarda una pila exacta: la misma poción, grado, etiqueta y registro. Los fantasmas "
        "de reserva guardan una posición para un tipo de botella, y las etiquetas cortas y los símbolos de grado se leen sin "
        "color.$(br2)Un $(item)portalotes$() se carga desde la estantería o la repone en la cuna delantera. Con agua "
        "canalizada, la estantería llena las botellas vacías de sus posiciones (250 mB cada una) mientras está inactiva. "
        "Consulta " + L('storage/rack', 'Estanterías') + ".",
    ],
    'controls/keys': [
        "Todas las teclas se pueden reasignar en Controles, y esta tarjeta muestra siempre la asignación actual. Ninguna acción "
        "requiere dos teclas a la vez.$(br2)Apunta a una parte (o recórrelas con " + K('next_target') + ") y haz clic en ella "
        "(o pulsa " + K('activate') + "). Mantén " + K('work') + " para trabajar con la herramienta en la mano (o configúralo "
        "como alternancia) y muévela con las flechas. " + K('put_down') + " deja una herramienta o devuelve una botella "
        "llevada. " + K('effort') + " cambia el esfuerzo; " + K('posture') + " barre el fondo con la pala.",
    ],
    'controls/keyboard_only': [
        "Toda estación se puede trabajar sin ratón. " + K('next_target') + " y " + K('previous_target') + " recorren las "
        "partes, primero las que el trabajo necesita ahora; " + K('activate') + " usa la parte seleccionada.$(br2)Con una "
        "herramienta en la mano, mantén " + K('work') + " y la herramienta trabaja con pasadas regulares al esfuerzo elegido; "
        "las flechas y " + K('tool_forward') + "/" + K('tool_back') + " la mueven. Quemadores y válvulas avanzan con "
        + K('increase') + " y " + K('decrease') + ".",
        "La acción de lote " + K('batch') + " seguida de una parte vierte, llena, coloca o toma todo por turno. " + K('seal')
        + " sella el lote, " + K('withdraw') + " retira uno intacto, " + K('drawer') + " abre el cajón, " + K('book')
        + " la búsqueda completa de recetas, " + K('next_station') + " pasa a la siguiente estación y " + K('practice')
        + " empieza una práctica. " + K('inspect') + " mira más de cerca; " + K('help') + " muestra todas las teclas.",
        "Trabajo solo con teclado, indicaciones mínimas, movimiento reducido y vista a la altura de los ojos.",
    ],
    'controls/camera': [
        "Una vista de trabajo lleva la cámara de tus ojos a un primer plano sobre el aparato. Tu cuerpo se queda donde está, "
        "con su alcance y su vulnerabilidad; el servidor comprueba cada acción desde tus ojos.$(br2)$(l)Estilos de cámara$() "
        "(opciones del cliente): $(thing)CLOSE_UP$() se desliza al entrar y salir, $(thing)INSTANT$() corta, $(thing)EYE$() "
        "nunca mueve la cámara. El movimiento reducido convierte el primer plano en un corte. Donde no hay sitio para un "
        "primer plano (techo bajo, una pared detrás) la vista trabaja desde tus ojos y lo dice; las paredes nunca se vuelven "
        "transparentes.",
        "La cámara permanece en la estación mientras el cajón, la búsqueda de recetas o este cuaderno están abiertos encima, "
        "y vuelve a la vista de trabajo al cerrarlos.$(br2)Tu salud, comida, armadura, aire y barra rápida siguen visibles "
        "con cualquier estilo.",
    ],
    'controls/leaving': [
        "Escape, la tecla de inventario o una tecla de movimiento con las manos vacías salen de la vista de trabajo. Salir deja "
        "tus herramientas y devuelve lo que llevas; nunca sella ni cancela el lote, que sigue mientras estés cerca.$(br2)Recibir "
        "daño, morir, cambiar de dimensión, alejarte fuera de alcance o desconectarte también cierra la vista y deja todas las "
        "herramientas. Perder el foco de la ventana suelta cualquier tecla o botón pulsado. Nada se reanuda solo.",
    ],
    'preparation/families': [
        "Todo reactivo preparable se comporta como una de cinco familias. La familia decide cómo responde el cuenco a la mano "
        "y a la rasqueta, cómo es un buen punto final y qué provoca el sobretrabajo.$(br2)La familia viene del perfil del "
        "reactivo en este servidor, no de su aspecto: dos objetos parecidos pueden prepararse de forma distinta.",
        "Las cinco familias una al lado de otra, cada una hasta su punto final y más allá.",
    ],
    'preparation/endpoints': [
        "En el cuenco no hay cuenta atrás. En cuanto el material es utilizable, la taza de dosis lo acepta, y dejar la mano "
        "siempre es seguro.$(br2)La extracción premia tres cosas: alcanzar el $(thing)punto final$() del reactivo (su ventana "
        "de buena textura), una textura $(thing)uniforme$() en todo el cuenco y la $(thing)contención$(): sin finos por "
        "sobretrabajo ni grumos en el borde.",
        "$(l)El sobretrabajo$() parece deterioro, no progreso: cristales y escamas se vuelven polvo, las fibras se deshacen, el "
        "material blando se convierte en pasta que trepa por el borde, los líquidos hacen espuma. Cada cosa cuesta extracción."
        "$(br2)Plegar con la rasqueta corrige las zonas irregulares y devuelve la pasta del borde; nunca deshace los finos.",
    ],
    'preparation/kits': [
        "Una unidad preparada de un reactivo, con su extracción.",
        "Un kit conserva la identidad del reactivo original y su extracción. Funciona exactamente en las rutas donde funciona "
        "el reactivo crudo, y en ninguna otra: un kit nunca sustituye a otro ingrediente.$(br2)Los kits solo se apilan con kits "
        "del mismo reactivo y la misma extracción. Una ruta que necesita una unidad usa un kit; la taza de dosis toma el mejor "
        "kit que preparaste, salvo que elijas otro.",
        "Del mortero al kit y a la taza de dosis, y la extracción frente al control de la elaboración.",
    ],
    'brewing/routes': [
        "Prepara botellas y reactivos en el caldero y el atril muestra el lote que forman: el resultado, las raciones, cada "
        "dosis en orden, el combustible y lo que falta. Si encajan varias rutas, haz clic en el libro para pasar página.$(br2)"
        "La página es una vista previa. Volcar la primera botella acepta exactamente la página que leíste; si los suministros "
        "o la página cambiaron entre tanto, se rechaza el vuelco y no se gasta nada.",
        "La búsqueda completa (" + K('book') + " o clic derecho en el atril) busca todas las rutas que admite este servidor, "
        "prepara botellas exactas desde el caldero, tu inventario o un portalotes seleccionado, y convierte la ruta elegida en "
        "la página.$(br2)Empezar desde una poción que ya tienes cobra solo los pasos restantes: de Rara a Rapidez solo hace "
        "falta azúcar.",
        "La página directa, la búsqueda completa, suministros que faltan, raciones y empezar a mitad de camino.",
        "Abre el catálogo de recetas en vivo.",
    ],
    'brewing/heat': [
        "$(l)El calor$() tiene inercia: la llama responde al quemador al instante, el líquido le sigue despacio. Las burbujas "
        "que revientan en la superficie indican que está caliente; un hervor fuerte es demasiado. Cada reacción tiene una "
        "franja ideal, y reaccionar dentro de ella da el control térmico completo.$(br2)$(l)La agitación$() incorpora cada "
        "dosis; la superficie muestra trozos sin disolver hasta que termina. Agitar de más altera la reacción, y la superficie "
        "lo muestra a su manera.",
        "$(l)El reposo$() es parte del trabajo. Tras la última dosis, baja el quemador y deja que la superficie se calme: una "
        "superficie asentada es la señal de que el lote se puede embotellar, no un momento muerto. Toda familia se calma en "
        "reposo, así que un lote en reposo siempre llega a estar listo.$(br2)Los problemas de calor y de agitación son "
        "distintos: un error cuesta una penalización.",
        "Inercia térmica, calor útil, agitación excesiva y por qué importa reposar.",
    ],
    'brewing/posture': [
        "La pala trabaja cerca de la superficie por defecto. Mantén el botón izquierdo mientras remueves (o alterna con "
        + K('posture') + ") para barrer el fondo.$(br2)En los lotes empezados desde 1.2, la postura importa donde una familia "
        "la nombra: el sedimento pesado solo se levanta barriendo el fondo, las motas flotantes se hunden trabajando en la "
        "superficie, la espuma ligera se asienta con pliegues lentos y profundos, y las vetas espesas se incorporan mejor desde "
        "abajo. Las demás familias la ignoran.",
        "Los lotes empezados antes de que existiera la postura mantienen sus reglas originales: la postura no cambia nada en "
        "ellos, y sus indicaciones lo dicen.$(br2)" + K('effort') + " elige pasadas suaves, normales o firmes. El esfuerzo es "
        "un ritmo, no una bonificación: el servidor mide tus pasadas, y moverse más rápido o tener una pantalla más rápida no "
        "da nada extra.",
        "Trabajo en superficie y en el fondo, el esfuerzo y su equivalente con teclado.",
    ],
    'brewing/reactions': [
        "Cada ruta pertenece a una familia de reacción (basada en nueve patrones básicos o definida por el servidor en "
        "paquetes de datos). La familia decide qué errores alteran el lote y qué muestra la superficie, así que el líquido "
        "te dice lo que necesita. Las tarjetas de abajo describen las nueve principales, con la señal a vigilar y el "
        "tratamiento que ayuda.$(br2)Son lecturas del proceso real: la familia nunca añade una segunda puntuación.",
        "Un ejemplo de cada familia, su señal y su tratamiento.",
    ],
    'brewing/transfers': [
        "Las botellas y las tazas de dosis se llevan: levantar, acercar a la abertura, volcar. El vuelco se ve al instante, "
        "pero el chorro solo corre cuando el servidor lo acepta, y un vuelco rechazado devuelve la botella intacta.$(br2)Los "
        "vertidos y llenados van a su ritmo: una acción de lote mueve las botellas una tras otra, cada una con su propio "
        "horario. Detener una secuencia deja donde estaba todo lo que aún no se movió.",
        "El caño solo llena botellas reservadas, cada una con una ración terminada y exactamente sus metadatos. Un destino "
        "lleno pausa el llenado; nada se pierde, se vuelve a tirar ni se cuenta dos veces.$(br2)Dos botellas pueden parecer "
        "iguales y ser pociones distintas: el caldero se guía por lo que es cada botella, nunca por su color.",
        "Tomar, alinear, volcar, fluir, parar, devolver y llenar en secuencia.",
    ],
    'brewing/finishing': [
        "Algunos pasos solo cambian el recipiente: la pólvora hace una poción arrojadiza; el aliento de dragón, una "
        "persistente. En el caldero esto es el $(thing)acabado$(): coloca el modificador, cierra la tapa y espera la "
        "transformación temporizada.$(br2)El acabado no es una segunda tirada de calidad. Las botellas conservan su calidad y "
        "su registro, no se vuelve a cobrar ningún paso anterior y no se da de nuevo ninguna recompensa de elaboración.",
        "Colocar, cerrar y el cambio temporizado, sin volver a tirar nada.",
    ],
    'alembic/purification': [
        "La purificación toma tres pociones idénticas y da dos mejores (seis dan cuatro). Llena la camisa con agua, pon el "
        "accesorio en purificar, vierte la carga, cierra la abrazadera y ajusta el quemador y el refrigerante.$(br2)El "
        "condensado llega en tres $(thing)fracciones$(): primero las $(thing)cabezas$() turbias, después el $(thing)corazón$() "
        "claro y luego las $(thing)colas$() brumosas. Mueve el desviador para que solo el corazón llegue al receptor; cabezas y "
        "colas van al desecho.",
        "Un linaje de poción se purifica una sola vez, y la purificación sube la calidad solo hasta un tope; nunca baja una "
        "poción que ya está por encima. Reelaborar una poción purificada conserva su linaje, así que no se puede purificar de "
        "nuevo.$(br2)Hasta que se condensa la primera gota, la carga se puede retirar entera; después, la destilación está "
        "comprometida.",
        "Carga, refrigerante, cabezas, corazón y colas, el receptor y el tope.",
    ],
    'alembic/fractions': [
        "Cada fracción se ve y suena distinta, no solo por el color: las cabezas gotean de forma irregular como una neblina "
        "turbia, el corazón gotea claro y constante, las colas llegan brumosas y lentas. Las lecturas numéricas (opción del "
        "cliente) también las nombran.$(br2)El refrigerante decide lo limpio que condensa el vapor: poco y las fracciones se "
        "mezclan, demasiado y la destilación se atasca. El volante ajusta el caudal; la camisa muestra cuánta agua queda.",
    ],
    'alembic/reclamation': [
        "Con el accesorio en recuperar, el alambique convierte pociones no deseadas en $(item)sal alquímica gastada$() y sus "
        "botellas de vidrio. Necesita combustible y trabaja solo, sin que nadie lo atienda; irse no lo detiene.$(br2)La sal "
        "tiene usos menores: con una bolsa de tinta da dos tintes grises, y con un bloque o panel de vidrio da su versión "
        "tintada de gris claro. Es un subproducto, no un paso de progresión.",
        "Lo que deja la recuperación.",
        "Elegir el accesorio, la carga, el trabajo desatendido y los resultados.",
    ],
    'storage/rack': [
        "Coloca y toma botellas directamente en cada posición; tomar en grupo recoge todas las pilas iguales a la que eliges. "
        "Una posición reservada muestra un filtro fantasma translúcido y solo acepta ese tipo de botella; una ocupada muestra "
        "la botella real.$(br2)Una posición nunca mezcla pociones distintas: grado, etiqueta y registro deben coincidir "
        "exactamente. Cargar o reponer con un portalotes muestra antes la vista previa de cada balda, señalando destinos y "
        "posibles conflictos.",
        "Seis posiciones exactas, fantasmas de reserva, etiquetas, cargar y descargar.",
    ],
    'storage/carrier': [
        "Seis pilas exactas, una ranura seleccionada y una carga con nombre.",
        "Usa un portalotes en la cuna de la estantería: previsualiza y carga las botellas de la estantería, o la repone desde "
        "el portalotes usando los fantasmas de reserva. Su ranura seleccionada es lo que descargas o equipas; la tecla de "
        "equipar pone la pila seleccionada en tu mano.$(br2)Pon nombre a una carga para recordar para qué es el portalotes. "
        "Con Curios instalado (y activado), también puede llevarse en la ranura del cinturón. Con Immersive Tanning, el cuero "
        "de atar da un portalotes con correas: otro aspecto, la misma capacidad.",
    ],
    'storage/labels': [
        "Sostén una poción terminada en una mano y usa el cuaderno con la otra: se abre el editor de etiquetas de exactamente "
        "esa poción. Las etiquetas aparecen en las baldas de la estantería y en las descripciones.$(br2)La identidad es más que "
        "un nombre o un color: la poción en sí, su calidad y su registro. Dos botellas idénticas en apariencia pueden ser "
        "distintas, y la estantería, el portalotes y el caldero las mantienen separadas.",
    ],
    'quality/score': [
        "$(l)La extracción$() (E) viene de la preparación; un reactivo crudo cuenta 50. $(l)El control$() (C) viene del "
        "caldero: calor, incorporación y asentamiento. La calidad es $(thing)(E + 3C) / 4$(), redondeada.$(br2)Grados: "
        "$(thing)Tosca$() 0-34, $(thing)Corriente$() 35-69, $(thing)Fina$() 70-89, $(thing)Obra maestra$() 90-100. Los "
        "símbolos de grado aparecen en botellas y baldas, así que ningún grado depende del color.",
        "Entrada cruda frente a preparada, el control de la elaboración y lo que cambia.",
    ],
    'quality/effects': [
        "Con calidad 50 una poción es exactamente la corriente. Las duraciones finitas que enumera su política de efectos "
        "escalan de 0,8x con 0 a 1,2x con 100. Beber tarda hasta cuatro ticks más o menos.$(br2)Nunca cambian: amplificadores, "
        "efectos instantáneos, duraciones infinitas y conjuntos mixtos como el maestro tortuga. Las arrojadizas, las nubes "
        "persistentes y las flechas con punta siguen las mismas reglas.",
    ],
    'quality/lineage': [
        "Seguir elaborando una poción terminada (un modificador, un recipiente) conserva la menor de las dos puntuaciones: la "
        "calidad no se puede lavar hacia arriba reelaborando. Solo la purificación la sube, una vez por linaje y hasta su tope."
        "$(br2)Cada botella recuerda a quien la elaboró y, tras la purificación, a quien la refinó. El registro sigue a la "
        "poción en arrojadizas, persistentes y flechas con punta.",
    ],
    'cooperation/parts': [
        "Las estaciones se comparten parte a parte, no por persona. Tomar una herramienta o un mando reclama esa parte durante "
        "unos segundos, que se renuevan mientras la usas; otro jugador puede trabajar otra parte a la vez.$(br2)Cuando dos "
        "jugadores buscan la misma parte, el servidor se la da a uno; al otro se le avisa y no se pierde nada.",
        "Todo el que hace trabajo productivo es participante. El lote sigue acreditado a quien lo empezó; los que ayudan se "
        "registran como asistentes.$(br2)Leer este cuaderno mientras otro trabaja nunca pausa ni sella su lote.",
        "Dos jugadores, dos mandos, una parte disputada y mérito compartido.",
    ],
    'cooperation/attendance': [
        "Un lote en marcha está atendido mientras quien lo elabora o un participante se queda dentro del alcance de "
        "participantes del servidor. Si nadie lo está durante dos segundos, se sella solo: el quemador se apaga y las "
        "herramientas descansan.$(br2)Un lote que estaba en marcha cuando su chunk se descargó o el servidor se detuvo vuelve "
        "sellado. Nada avanza nunca sin conexión. La recuperación es la excepción: funciona desatendida.",
    ],
    'recovery/sealing': [
        "Cierra la tapa (o pulsa " + K('seal') + ") para sellar un lote cuando quieras. Sellar apaga el quemador y deja las "
        "herramientas; nada cambia hasta que se vuelve a usar la tapa, la abrazadera o el cuenco, y el lote sigue exactamente "
        "donde se quedó.$(br2)Un lote intacto se puede retirar devolviéndolo todo: en el caldero hasta que entra la primera "
        "dosis, en el alambique hasta que empieza la condensación. Después, el trabajo está comprometido.",
        "Irse, sellar, romper, llevar y reinstalar un trabajo.",
    ],
    'recovery/batches': [
        "Un trabajo entero, para llevar.",
        "Romper una estación con un trabajo dentro suelta un lote de recuperación con el trabajo entero, incluidas las raciones "
        "aún sin embotellar. Instálalo en una estación inactiva del mismo tipo: entra sellado, exactamente como estaba.$(br2)"
        "Si falta un mod o un paquete de datos que el trabajo necesita, el trabajo queda retenido con un motivo en vez de "
        "cambiarse o borrarse, y vuelve cuando vuelven los datos. Los trabajos de versiones más nuevas se conservan intactos.",
    ],
    'recovery/blocked': [
        "Un receptor, bandeja o inventario lleno pausa la entrega y guarda los resultados pendientes en recuperación en lugar "
        "de soltar sobrantes al suelo: nada se borra, se vuelve a tirar ni se otorga dos veces. La estación indica la ranura "
        "bloqueada; haz sitio y continúa.$(br2)Un resultado terminado también puede ser rechazado (vetado) por una regla o por "
        "otro mod. Los materiales quedan retenidos con el motivo visible hasta que se recuperen.",
        "Un receptor lleno y un resultado rechazado, resueltos sin reiniciar.",
    ],
    'recovery/troubleshooting': [
        "$(l)«Fuera de alcance» / «Algo se interpone»$(): acércate o despeja la línea de visión; el servidor comprueba ambas "
        "cosas.$(br2)$(l)«Otra persona lo está usando»$(): otro jugador tiene esa parte; usa otra o espera.$(br2)$(l)«La página "
        "cambió»$(): los suministros o la ruta cambiaron antes del primer vertido; vuelve a leer la página y vuelca de nuevo.",
        "$(l)«No se puede usar aquí»$(): el objeto no pertenece a ninguna parte de esta estación, o no ahora.$(br2)$(l)«Este "
        "servidor lo ha desactivado»$(): un ajuste del servidor (modo de elaboración, purificación, recuperación) lo impide; "
        "consulta " + L('world/stands', 'Modos del soporte para pociones') + ".$(br2)$(l)«Retenido: faltan datos»$(): falta un "
        "mod o un paquete de datos que necesita el trabajo; el trabajo espera seguro hasta que vuelva.",
        "$(l)Un lote sellado$(): usa su tapa, abrazadera o cuenco para reabrirlo.$(br2)$(l)No pasa nada al volcar$(): el chorro "
        "solo corre cuando el servidor lo acepta; un rechazo dice por qué junto a la botella.$(br2)Para quien hace paquetes de "
        "mods, $(thing)/immersivebrewing report$() enumera exactamente lo que admite este paquete y por qué.",
    ],
    'workspace/recipes': [
        "Busca todas las rutas que admite este servidor, con raciones, costes y restos.",
        "El catálogo viene del servidor, no de suposiciones. Un recorrido que se detuvo en un límite lo dice; una alternativa "
        "omitida por una búsqueda no es una no admitida. Las rutas contextuales aparecen cuando sus entradas están de verdad en "
        "la bandeja.",
    ],
    'workspace/favorites': [
        "Gestiona los favoritos: seleccionar uno en una estación, sustituir, quitar.",
        "Un favorito recuerda una ruta estable, que el servidor vuelve a resolver cada vez que la usas con lo que realmente hay "
        "preparado. Una ruta que ya no se resuelve se marca como obsoleta, no se cambia en silencio.$(br2)Hasta dieciséis "
        "favoritos; añadir uno más pregunta cuál sustituir.",
    ],
    'workspace/journal': [
        "Abre el diario: examinar un lote, seleccionar su ruta en una estación o repetir su preparación.",
        "El diario guarda tus últimos 32 lotes con su resultado y por qué salió así. Examinar funciona en cualquier parte; "
        "seleccionar o repetir una preparación necesita la estación en la que trabajas, y el servidor lo vuelve a comprobar.",
    ],
    'workspace/compatibility': [
        "Abre el informe de compatibilidad completo con el estado y el motivo de cada receta.",
        "$(l)Admitida$(): se elabora aquí con calidad en sus efectos. $(l)Solo metadatos$(): se elabora y gradúa, pero sus "
        "efectos mantienen su fuerza original. $(l)Excluida$(): desactivada por el servidor. $(l)No admitida$(): se indica el "
        "motivo.",
    ],
    'workspace/practice': [
        "$(l)La práctica$() se hace en una estación real e inactiva del tipo adecuado con los ajustes en vivo y las ayudas "
        "permitidas de este servidor, en tu propio cliente: no gasta nada, no produce nada y no cuenta para nada. Pulsa "
        + K('practice') + " en una estación inactiva o empieza una lección desde el taller; las solicitudes pendientes caducan "
        "o se cancelan limpiamente si se interrumpen, y las lecciones terminadas ofrecen consejos opcionales y reintento rápido."
        "$(br2)$(l)Las demostraciones$() (los botones Ver) solo muestran; la práctica es donde se prueba.",
        "Abre las lecciones de práctica.",
        "Primer lote.",
        "Accesibilidad y controles.",
    ],
    'world/stands': [
        "$(l)COEXIST$(): los soportes funcionan como siempre; una poción graduada que se sigue elaborando en un soporte "
        "conserva su linaje pero baja a calidad 50, salvo que solo cambie el recipiente.$(br2)$(l)REPLACE_COVERED$(): un soporte "
        "que solo contiene transformaciones que cubre el caldero no arranca; los modificadores se quedan en el soporte salvo "
        "que el servidor diga otra cosa.$(br2)$(l)DISABLED$(): no hay trabajos nuevos; los sellados se pueden reanudar.",
        "Lo que hace cada modo en un soporte (la demostración nunca cambia el ajuste de este servidor).",
    ],
    'world/automation': [
        "Las tolvas y tuberías pueden introducir botellas y reactivos desde arriba mientras la estación está inactiva (el "
        "mortero también desde los lados), combustible desde los lados en cualquier momento, y sacar por debajo el resultado "
        "terminado y no reservado. Los materiales de un trabajo nunca son accesibles.$(br2)Las tuberías de agua llenan las "
        "botellas vacías de una estantería inactiva. El caldero no es un depósito de fluidos: no guarda agua ni expone el "
        "contenido de las pociones.",
        "Suministros en reposo, combustible, extracción del resultado y llenado de agua en la estantería.",
    ],
    'world/mods': [
        "Las pociones de otros mods se elaboran en el caldero cuando sus recetas están registradas en el registro de "
        "elaboración; cada ruta se reproduce a través de él antes de ofrecerse. El soporte opcional integrado cubre 35 módulos "
        "de mods de pociones con interruptores por mod en la configuración que dejan intactos los paquetes de datos del "
        "usuario, y los servidores pueden asignar reactivos adicionales en la configuración.$(br2)Curios añade una ranura de "
        "cinturón para el portalotes, el panel de inspección integrado cede el paso automáticamente a Jade, The One Probe y "
        "WTHIT, y los mods hermanos añaden la forja de la pala de hierro, portalotes con correas y encantamiento de palas.",
        "Contenido de mods opcionales, mostrado solo si está instalado.",
    ],
}

CARD_TEXT = {
    'book.immersive_brewing.card.unavailable': 'No se pudo dibujar esta tarjeta; el resto de la entrada sigue siendo válido.',
    'book.immersive_brewing.card.live': 'En vivo: datos de este servidor',
    'book.immersive_brewing.card.example': 'Ejemplo: el servidor aún no ha enviado sus datos',
    'book.immersive_brewing.card.keys': 'Teclas actuales',
    'book.immersive_brewing.card.quality': 'La calidad en este servidor',
    'book.immersive_brewing.card.quality.formula': 'Q = (E + 3C) / 4',
    'book.immersive_brewing.card.quality.grades': 'Tosca 0-34 · Corriente 35-69 · Fina 70-89 · Obra maestra 90-100',
    'book.immersive_brewing.card.quality.duration': 'Duraciones: x%s con 0, x%s con 100',
    'book.immersive_brewing.card.quality.drink': 'Cambia el tiempo de beber: %s',
    'book.immersive_brewing.card.yes': 'sí',
    'book.immersive_brewing.card.no': 'no',
    'book.immersive_brewing.card.alembic': 'La purificación en este servidor',
    'book.immersive_brewing.card.alembic.allowed': 'Purificación permitida: %s',
    'book.immersive_brewing.card.alembic.cap': 'Mejora la calidad hasta: %s',
    'book.immersive_brewing.card.alembic.times': 'Veces por linaje de poción: %s',
    'book.immersive_brewing.card.alembic.reclaim': 'Recuperación permitida: %s',
    'book.immersive_brewing.card.attendance': 'La asistencia en este servidor',
    'book.immersive_brewing.card.attendance.range': 'Alcance de participantes: %s bloques',
    'book.immersive_brewing.card.attendance.station': 'Alcance de la estación: %s bloques',
    'book.immersive_brewing.card.mode': 'El soporte para pociones de este servidor',
    'book.immersive_brewing.card.mode.modifiers': 'Los modificadores pasan al caldero: %s',
    'book.immersive_brewing.card.mods': 'Instalado aquí',
    'book.immersive_brewing.card.mods.none': 'No hay mods de pociones opcionales instalados.',
    'book.immersive_brewing.card.catalog': 'El catálogo en este servidor',
    'book.immersive_brewing.card.catalog.syncing': 'Esperando el catálogo del servidor...',
    'book.immersive_brewing.card.catalog.counts': 'Admitidas %s · Solo metadatos %s · Excluidas %s · No admitidas %s',
    'book.immersive_brewing.card.catalog.arrow': 'Aviso: hay un conflicto de recetas de flechas con punta.',
    'book.immersive_brewing.card.favorites': 'Tus favoritos',
    'book.immersive_brewing.card.favorites.none': 'Aún no hay favoritos. Marca una ruta con una estrella en la búsqueda de recetas.',
    'book.immersive_brewing.card.favorites.count': '%s de %s',
    'book.immersive_brewing.card.journal': 'Tu último lote',
    'book.immersive_brewing.card.journal.none': 'Aún no hay ningún lote registrado.',
    'book.immersive_brewing.card.journal.recent': 'Recientes: %s lotes',
    'book.immersive_brewing.card.pinned': 'Lista fijada',
    'book.immersive_brewing.card.pinned.none': 'No hay nada fijado. Fija una ruta en la búsqueda de recetas para tener aquí y en pantalla su lista.',
    'book.immersive_brewing.card.compatibility': 'Informe de soporte',
    'book.immersive_brewing.card.route': 'Esta ruta aquí',
    'book.immersive_brewing.card.route.unknown': 'Este servidor no ofrece esa ruta, o aún no ha enviado su catálogo.',
    'book.immersive_brewing.card.route.supported': 'Admitida: %s rutas la producen',
    'book.immersive_brewing.card.family': 'Familia',
    'book.immersive_brewing.card.family.examples': 'En este servidor: %s',
    'book.immersive_brewing.card.family.examples.none': 'Ningún reactivo de este servidor se prepara así.',
    'book.immersive_brewing.card.reaction.cue': 'Señal:',
    'book.immersive_brewing.card.reaction.treat': 'Tratamiento:',
    'book.immersive_brewing.card.reaction.posture': 'Postura:',
    'book.immersive_brewing.ponder.from_notebook': 'Abierta desde el cuaderno del alquimista',
    'book.immersive_brewing.watch': 'Ver: %s',
    'book.immersive_brewing.watch.tooltip': 'Abre la demostración. Se reproduce en su propio mundito y no cambia nada.',
    'book.immersive_brewing.watch.unavailable': 'Las demostraciones necesitan Ponder (incluido con Create, o por separado). La práctica siempre está disponible.',
    'book.immersive_brewing.watch.missing': 'Demostración desconocida: %s',
    'book.immersive_brewing.workspace': 'Abrir en el taller',
    'book.immersive_brewing.workspace.tooltip': 'La pantalla en vivo del cuaderno. Las acciones productivas se vuelven a comprobar en la estación.',
    'notebook.immersive_brewing.reference': 'Referencia',
    'notebook.immersive_brewing.reference.tooltip': 'Volver a los capítulos del cuaderno.',
    'notebook.immersive_brewing.read.prompt': 'Tu lote está en marcha. Leer el cuaderno:',
    'notebook.immersive_brewing.read.seal': '[1] Sellarlo y leer',
    'notebook.immersive_brewing.read.continue': '[2] Leer mientras sigue',
    'notebook.immersive_brewing.read.cancel': '[Esc] Quedarse en la estación',
    'notebook.immersive_brewing.read.working': 'El lote de %s sigue en marcha; tus herramientas se han dejado.',
    'notebook.immersive_brewing.read.returned': 'De vuelta en la estación; nada se ha reanudado solo.',
}

FAMILY_TEXT = {
    'crystalline': ('Cristalina', 'Presiona para fracturar los granos y luego muele de forma uniforme. Los trozos encogen y se apagan al romperse.',
                    'De más: un polvo brillante (finos) se asienta en el cuenco.'),
    'fibrous': ('Fibrosa', 'Muele para acortar las hebras; presionar hace poco. Devuelve desde el borde las hebras apelmazadas.',
                'De más: las hebras se deshacen en papilla; descuidadas: se apelmazan en el borde.'),
    'soft': ('Blanda', 'Presiona para comprimir y muele hasta una pulpa. Baja con la rasqueta la pasta del borde.',
             'De más: la pasta trepa por el borde y forma grumos.'),
    'brittle': ('Quebradiza', 'Presiones ligeras rompen rápido las escamas finas; muele con suavidad.',
                'De más: las escamas se deshacen en polvo muy deprisa.'),
    'liquid': ('Líquida', 'Pliega en vez de presionar: las vetas se mezclan al trabajarlas.',
               'De más: la superficie hace espuma.'),
}

REACTION_TEXT = {
    'generic': ('Genérica', 'La superficie solo muestra el calor, los trozos sin disolver y la calma.', 'Caliéntala, remueve hasta disolver, reposa.', ''),
    'light_foam': ('Espuma ligera', 'Sube una espuma fina cuando se remueve con demasiada viveza.', 'Pliega con suavidad; ir más despacio deja asentarse la capa.',
                   'Los pliegues lentos y profundos asientan la espuma.'),
    'dense_sediment': ('Sedimento denso', 'El material pesado se asienta mientras el líquido está quieto.',
                       'Las pasadas amplias lo levantan; en reposo se asienta limpiamente.', 'Barre el fondo para levantarlo.'),
    'delicate_shimmer': ('Brillo delicado', 'Un brillo frágil se rompe si se remueve con fuerza.', 'Un plegado paciente y cuidadoso lo conserva.', ''),
    'magma_streaks': ('Vetas de magma', 'Las cintas espesas solo se ablandan cuando está caliente.', 'Caliéntalo y luego incorpora las vetas plegando.',
                      'Se incorporan mejor desde abajo.'),
    'suspended_bubbles': ('Burbujas suspendidas', 'Agitar sin control atrapa gas en el líquido.', 'Un movimiento tranquilo lo libera; el reposo lo suelta despacio.', ''),
    'dark_whorls': ('Remolinos oscuros', 'Cada dosis deja cintas oscuras.', 'Mezclar las dispersa; un reposo tranquilo las aclara despacio.', ''),
    'aligning_glints': ('Destellos que se alinean', 'Los granos necesitan mezclarse para disolverse.',
                        'Mezcla hasta disolver y deja que los destellos se alineen en reposo; remover los vuelve a dispersar.', ''),
    'floating_motes': ('Motas flotantes', 'Las motas se quedan encima del líquido.', 'Pasadas suaves y amplias las hunden; la turbulencia las expulsa.',
                       'Trabájalas en la superficie.'),
}

LESSONS = {
    'first_brew': 'Primer lote', 'choosing_route': 'Elegir una ruta', 'prepared_reagents': 'Reactivos preparados',
    'preparation_materials': 'Los cinco materiales', 'heat_and_settling': 'Calor y asentamiento',
    'reaction_families': 'Las nueve familias de reacción', 'paddle_posture': 'Postura de la pala',
    'controlled_transfers': 'Trasvases controlados', 'container_finishing': 'Acabado del recipiente', 'purification': 'Purificación',
    'reclamation': 'Recuperación', 'rack_and_carrier': 'Estantería y portalotes', 'quality_in_practice': 'La calidad en la práctica',
    'cooperative_brewing': 'Elaboración cooperativa', 'seal_and_recover': 'Sellar y recuperar',
    'blocked_output': 'Salida bloqueada y vetos', 'stand_modes': 'Modos del soporte para pociones', 'automation': 'Automatización',
    'optional_integrations': 'Integraciones opcionales', 'access_and_controls': 'Accesibilidad y controles',
}

PONDER_TOPICS = {
    'brewing': ('Elaboración', 'El caldero: rutas, calor, agitación, trasvases y acabados'),
    'preparation': ('Preparar reactivos', 'El mortero, sus cinco familias de materiales y los kits preparados'),
    'distillation': ('El alambique', 'Purificación y recuperación'),
    'storage': ('Estanterías y portalotes', 'Almacenaje exacto, reservas y transporte'),
    'workshop': ('El taller', 'Calidad, cooperación, recuperación, soportes, automatización y accesibilidad'),
}

PONDER = {
    'first_brew': ('Tu primer lote', [
        "Prepara los suministros: tres botellas de agua en el riel, la verruga y el azúcar en la bandeja, polvo de blaze en la portezuela y una pala en su soporte.",
        "El atril muestra el lote que forman. Volcar la primera botella inicia exactamente ese lote; antes no se gasta nada.",
        "Calienta el líquido con el quemador hasta que suban burbujas pequeñas.",
        "Vuelca la primera dosis y remueve mientras aún floten trozos.",
        "Cuando la superficie se calme, añade la siguiente dosis y vuelve a remover.",
        "Baja el quemador y deja reposar: una superficie asentada es la señal para embotellar.",
        "El caño llena cada botella reservada con una ración terminada.",
        "En esta demostración las esperas se acortan.",
    ]),
    'choosing_route': ('Elegir una ruta', [
        "El atril muestra lo que hacen los suministros preparados: resultado, raciones, cada dosis y el combustible.",
        "Lo que falta aparece como un fantasma tenue donde va.",
        "Cuando encajan varias rutas, pasa la página. Solo se acepta la página que leíste al volcar la primera botella.",
        "Si los suministros cambian antes del primer vertido, el vuelco se rechaza y no se gasta nada.",
        "La búsqueda completa encuentra todas las rutas del servidor y convierte la elegida en la página.",
        "Empezar desde pociones raras cobra solo el paso restante: aquí, solo el azúcar.",
    ]),
    'prepared_reagents': ('Reactivos preparados', [
        "Pon hasta cuatro unidades de un reactivo preparable en el cuenco.",
        "Trabaja con la mano hasta que la textura sea uniforme y raspa el resultado a la taza de dosis.",
        "Cada unidad se convierte en un kit de reactivo preparado con la extracción del cuenco.",
        "El kit sigue siendo ese reactivo: solo se elabora donde se elaboraría el reactivo crudo.",
        "La extracción cuenta una vez en la calidad y el control del caldero tres: elaborar bien es lo que más importa.",
    ]),
    'preparation_materials': ('Los cinco materiales', [
        "Cristalina: presiona para fracturar y luego muele de forma uniforme. Con sobretrabajo se vuelve un polvo brillante.",
        "Fibrosa: muele para acortar las hebras y devuelve desde el borde las apelmazadas.",
        "Blanda: presiona y muele hasta una pulpa; baja la pasta del borde.",
        "Quebradiza: presiones ligeras rompen rápido las escamas. Con sobretrabajo se deshacen en polvo.",
        "Líquida: pliega en vez de presionar. Con sobretrabajo hace espuma.",
        "La familia de cada reactivo viene de su perfil en el servidor, no de su aspecto.",
    ]),
    'heat_and_settling': ('Calor y asentamiento', [
        "La llama responde al quemador al instante; el líquido se calienta despacio.",
        "Burbujas pequeñas que revientan en la superficie: el líquido está lo bastante caliente.",
        "Un hervor fuerte es demasiado calor. La superficie muestra el problema.",
        "Remover de más también altera la reacción, a su manera.",
        "Reposar deja asentarse la superficie. Una superficie asentada es un estado de trabajo, no tiempo muerto.",
    ]),
    'reaction_families': ('Las nueve familias de reacción', [
        "Genérica: calentar, disolver, reposar. Sin señal especial.",
        "Espuma ligera: remover con viveza levanta espuma; plegar con suavidad la asienta.",
        "Sedimento denso: se asienta en quietud; barre el fondo para levantarlo.",
        "Brillo delicado: remover fuerte lo rompe; pliega con paciencia.",
        "Vetas de magma: caliéntalas primero y luego incorpóralas desde abajo.",
        "Burbujas suspendidas: agitar sin control atrapa gas; un movimiento tranquilo lo libera.",
        "Remolinos oscuros: mezclar dispersa las cintas oscuras que deja cada dosis.",
        "Destellos que se alinean: mezcla hasta disolver y deja que se alineen en reposo.",
        "Motas flotantes: húndelas con pasadas suaves y amplias en la superficie.",
        "Toda familia se calma en reposo, así que un lote en reposo siempre llega a estar listo.",
    ]),
    'paddle_posture': ('Postura de la pala', [
        "La pala trabaja cerca de la superficie por defecto.",
        "Mantén el botón, o alterna la postura, para barrer el fondo.",
        "El sedimento pesado solo se levanta cuando se barre el fondo.",
        "El esfuerzo marca el ritmo: suave, normal o firme. Moverse más rápido no da nada extra.",
        "Con el teclado, mantén Trabajar y la pala da pasadas regulares por sí sola.",
    ]),
    'controlled_transfers': ('Trasvases controlados', [
        "Levanta una botella, llévala sobre la abertura y vuélcala.",
        "El chorro solo corre cuando el servidor acepta el vuelco.",
        "Un vuelco rechazado devuelve la botella intacta: no se vertió nada.",
        "Una acción de lote mueve las botellas una tras otra, cada una con su propio horario.",
        "Detener una secuencia deja donde estaba cada botella que aún no se movió.",
        "El caño llena por turno las botellas reservadas, una ración terminada cada una.",
    ]),
    'container_finishing': ('Acabado del recipiente', [
        "Un lote terminado puede cambiar de recipiente: pólvora para arrojadiza, aliento de dragón para persistente.",
        "Coloca el modificador y cierra la tapa.",
        "El cambio tarda un tiempo fijo. No es una segunda tirada de calidad.",
        "Las botellas conservan su calidad y su registro; no se vuelve a cobrar nada anterior.",
    ]),
    'purification': ('Purificación', [
        "Llena la camisa con agua, pon el accesorio en purificar, vierte tres pociones idénticas y cierra la abrazadera.",
        "Ajusta el quemador y el refrigerante. El vapor condensa en la primera fracción: las cabezas turbias.",
        "Las cabezas van al desecho. Mueve el desviador al receptor cuando las gotas salgan claras.",
        "Se recoge el corazón claro: dos pociones mejores a partir de tres.",
        "Las colas llegan brumosas: vuelve a desviarlas al desecho.",
        "Un linaje de poción se purifica una vez, y solo hasta el tope. Una poción mejor nunca se rebaja.",
        "En esta demostración la destilación se acorta.",
    ]),
    'reclamation': ('Recuperación', [
        "Pon el accesorio en recuperar y carga las pociones no deseadas con combustible.",
        "Trabaja solo: nadie tiene que atenderlo.",
        "Deja sal alquímica gastada y las botellas de vidrio.",
        "La sal da tinte gris con una bolsa de tinta, o vidrio tintado gris claro con vidrio.",
    ]),
    'rack_and_carrier': ('Estantería y portalotes', [
        "Cada una de las seis posiciones guarda una pila exacta: la misma poción, grado, etiqueta y registro.",
        "Una posición reservada muestra una pequeña etiqueta fantasma y solo acepta ese tipo de botella.",
        "Las etiquetas cortas y los símbolos de grado se leen sin color.",
        "Un portalotes en la cuna carga las botellas de la estantería.",
        "O repone la estantería desde el portalotes, usando los fantasmas de reserva.",
    ]),
    'quality_in_practice': ('La calidad en la práctica', [
        "La calidad es (E + 3C) / 4: la extracción cuenta una vez, el control del caldero tres.",
        "Un reactivo crudo cuenta como extracción 50: la poción corriente.",
        "Un kit bien preparado sube la extracción; elaborar con cuidado sube el control.",
        "Con calidad 50 una poción es exactamente la corriente. Las duraciones escalan de 0,8x a 1,2x.",
        "Los amplificadores, los efectos instantáneos y los conjuntos mixtos nunca cambian.",
    ]),
    'cooperative_brewing': ('Elaboración cooperativa', [
        "Dos alquimistas pueden compartir una estación: uno remueve y el otro atiende el quemador.",
        "Cada parte la reclama quien la usa, durante unos segundos cada vez.",
        "Intentar tomar una parte que otro tiene se rechaza, y no se pierde nada.",
        "Todo el que trabaja es participante; el lote sigue acreditado a quien lo empezó.",
    ]),
    'seal_and_recover': ('Sellar y recuperar', [
        "Cierra la tapa para sellar un lote: el quemador se apaga y las herramientas descansan.",
        "Si te vas, se sella solo al cabo de un momento; nada avanza sin conexión.",
        "Romper la estación suelta un lote de recuperación con el trabajo entero dentro.",
        "Instálalo en una estación inactiva del mismo tipo: entra sellado, exactamente como estaba.",
        "Abre la tapa para seguir donde se quedó.",
    ]),
    'blocked_output': ('Salida bloqueada y vetos', [
        "Un receptor lleno pausa la entrega. Nada se pierde ni se vuelve a tirar.",
        "Haz sitio y la entrega continúa.",
        "Un resultado rechazado retiene los materiales en vez de consumirlos.",
        "El motivo se muestra en la estación; el lote se puede recuperar.",
    ]),
    'stand_modes': ('Modos del soporte para pociones', [
        "COEXIST: el soporte para pociones funciona junto al caldero.",
        "Una poción graduada que se sigue elaborando en un soporte baja a calidad 50, salvo que solo cambie el recipiente.",
        "REPLACE_COVERED: un soporte con solo transformaciones cubiertas no arranca.",
        "DISABLED: no hay trabajos nuevos; los sellados se pueden reanudar.",
        "Esta demostración solo muestra los modos. Nunca cambia el ajuste del servidor.",
    ]),
    'automation': ('Automatización', [
        "Las tolvas pueden introducir botellas y reactivos desde arriba mientras la estación está inactiva.",
        "El combustible entra por los lados en cualquier momento.",
        "El resultado terminado y no reservado se puede sacar por debajo. Los materiales de un trabajo nunca son accesibles.",
        "El agua canalizada a una estantería inactiva llena sus botellas vacías, 250 mB cada una.",
        "El caldero no es un depósito: no guarda agua ni expone el contenido de las pociones.",
    ]),
    'optional_integrations': ('Integraciones opcionales', [
        "Las pociones de otros mods se elaboran aquí cuando sus recetas están registradas en el registro de elaboración.",
        "Cada ruta se reproduce a través del registro antes de ofrecerse.",
        "El soporte para Apothecary, Potions Potions And More Potions, PotionsMaster y RPG Potions solo se carga con ellos.",
        "El informe de compatibilidad del cuaderno muestra lo que admite este servidor y por qué.",
    ]),
    'access_and_controls': ('Accesibilidad y controles', [
        "Toda estación se puede trabajar solo con el teclado: recorre las partes y usa la seleccionada.",
        "Mantén Trabajar y la herramienta da pasadas regulares; las flechas la mueven.",
        "Las indicaciones pueden ser mínimas, guiadas o detalladas. Las mínimas siguen mostrando rechazos y problemas.",
        "El movimiento reducido hace que la cámara corte; el estilo a la altura de los ojos nunca la mueve.",
        "Salir deja tus herramientas. Nada se reanuda solo.",
    ]),
}
