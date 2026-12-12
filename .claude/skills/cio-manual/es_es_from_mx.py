"""
es_mx -> es_es (Spain) for new lang strings: Spain vocabulary with article agreement, verbs,
number format (0,5 / 1.000) and a few agreement fixes. Generic rules only: context-dependent words
(cuarto = room or quarter, llave = wrench or tap, foco = bulb or spotlight, linterna, chico, piso)
are NOT handled here; write es_es by hand when a string uses them. Built 2026-11-14 from the pass
that made es_es.json; merge_manual_lang.py uses it when an entries file has no "es_es".
"""
import re



# (pattern, replacement) applied in order, case-sensitive; \b word boundaries. Determiners first.
R = []


def noun(mx_s, mx_p, es_s, es_p, mx_fem, es_fem):
    """Swap a noun, fixing articles in front of it."""
    art = {  # (mx article) -> es article, singular / plural
        True: {'la': 'el', 'una': 'un', 'esta': 'este', 'esa': 'ese', 'cada': 'cada', 'otra': 'otro', 'su': 'su', 'tu': 'tu'},
        False: {'el': 'la', 'un': 'una', 'este': 'esta', 'ese': 'esa', 'del': 'de la', 'al': 'a la', 'otro': 'otra'},
    }
    plural = {True: {'las': 'los', 'unas': 'unos', 'estas': 'estos', 'otras': 'otros'},
              False: {'los': 'las', 'unos': 'unas', 'estos': 'estas', 'otros': 'otras'}}
    if mx_fem != es_fem:
        for a, b in art[mx_fem].items():
            for A, B in ((a, b), (a.capitalize(), b[0].upper() + b[1:])):
                R.append((r'\b%s %s\b' % (A, mx_s), '%s %s' % (B, es_s)))
                R.append((r'\b%s %s\b' % (A, mx_s.capitalize()), '%s %s' % (B, es_s[0].upper() + es_s[1:])))
        for a, b in plural[mx_fem].items():
            for A, B in ((a, b), (a.capitalize(), b.capitalize())):
                R.append((r'\b%s %s\b' % (A, mx_p), '%s %s' % (B, es_p)))
    R.append((r'\b%s\b' % mx_p, es_p))
    R.append((r'\b%s\b' % mx_s, es_s))
    R.append((r'\b%s\b' % mx_p.capitalize(), es_p[0].upper() + es_p[1:]))
    R.append((r'\b%s\b' % mx_s.capitalize(), es_s[0].upper() + es_s[1:]))


noun('minirefri', 'minirefris', 'mini nevera', 'mini neveras', False, True)
noun('refrigerador', 'refrigeradores', 'frigorífico', 'frigoríficos', False, False)
noun('refri', 'refris', 'nevera', 'neveras', False, True)
noun('computadora', 'computadoras', 'ordenador', 'ordenadores', True, False)
noun('regadera', 'regaderas', 'ducha', 'duchas', True, True)
noun('excusado', 'excusados', 'inodoro', 'inodoros', False, False)
noun('tina', 'tinas', 'bañera', 'bañeras', True, True)
noun('cubeta', 'cubetas', 'cubo', 'cubos', True, False)
noun('balde', 'baldes', 'cubo', 'cubos', False, False)
noun('bocina', 'bocinas', 'altavoz', 'altavoces', True, False)
noun('apagador', 'apagadores', 'interruptor', 'interruptores', False, False)
noun('estufa', 'estufas', 'cocina', 'cocinas', True, True)
noun('lentes', 'lentes', 'gafas', 'gafas', False, True)
noun('tostador', 'tostadores', 'tostadora', 'tostadoras', False, True)
noun('bote de reciclaje', 'botes de reciclaje', 'papelera de reciclaje', 'papeleras de reciclaje', False, True)

VERBS = [
    ('prenderlas', 'encenderlas'), ('prenderlos', 'encenderlos'), ('prenderla', 'encenderla'), ('prenderlo', 'encenderlo'),
    ('prender', 'encender'), ('prende', 'enciende'), ('prenden', 'encienden'), ('prendan', 'enciendan'),
    ('prendido', 'encendido'), ('prendida', 'encendida'), ('prendidos', 'encendidos'), ('prendidas', 'encendidas'),
    ('Prende', 'Enciende'), ('Prender', 'Encender'), ('Prendido', 'Encendido'), ('Prendida', 'Encendida'),
    ('manejan', 'controlan'), ('maneja', 'controla'), ('manejar', 'controlar'),
    ('checar', 'comprobar'), ('checa', 'comprueba'),
]
for a, b in VERBS:
    R.append((r'\b%s\b' % a, b))


FIX = [
    (r'\bde el\b', 'del'), (r'\ba el\b', 'al'), (r'\bDe el\b', 'Del'),
    (r'enciende fuego', 'prende fuego'),
    (r'ninguna ordenador', 'ningún ordenador'), (r'altavoz pequeña', 'altavoz pequeño'), (r'Altavoz encendida', 'Altavoz encendido'),
    (r'habitación entero', 'habitación entera'), (r'altavoces propias', 'altavoces propios'),
    (r'ordenadores cercanas', 'ordenadores cercanos'),
    (r'su auricular y su altavoz', 'su auricular y su micrófono'),
    (r'faroles y la lámpara de pie 6 W encendidas', 'faroles y la lámpara de pie 6 W mientras están encendidos'),
    (r'mientras corre para cerrarla', 'mientras corre para cerrarlo'),
    (r'toca un radio de Beachparty conectado a ella', 'reproduce una radio de Beachparty conectada a él'),
    (r'\bun radio\b', 'una radio'), (r'\bUn radio\b', 'Una radio'),
    (r'\beste radio\b', 'esta radio'), (r'apaga el radio', 'apaga la radio'), (r'\bEl radio sisea', 'La radio sisea'),
    (r'\bel radio gana\b', 'la radio gana'),
    (r'\bel frigobar\b', 'la mini nevera'), (r'\bEl frigobar\b', 'La mini nevera'), (r'\bun frigobar\b', 'una mini nevera'),
    (r'\bfrigobar\b', 'mini nevera'), (r'\bFrigobar\b', 'Mini nevera'),
]



def mx_to_es(text: str) -> str:
    s = text
    for pat, rep in R:
        s = re.sub(pat, rep, s)
    for pat, rep in [(r'\bun foco\b', 'una bombilla'), (r'\bUn foco\b', 'Una bombilla'), (r'\bel foco\b', 'la bombilla'),
                     (r'\bfocos\b', 'bombillas'), (r'\bFoco\b', 'Bombilla'), (r'\bfoco\b', 'bombilla')]:
        s = re.sub(pat, rep, s)
    s = re.sub(r'(?<![%\w.\d])(\d+)\.(\d+)(?![\w.])', lambda m: m.group(0) if 'Physics ' + m.group(0) in s else m.group(1) + ',' + m.group(2), s)
    s = re.sub(r'(?<![%\w.,])(\d{1,3}),(\d{3})(?!\d)', r'\1.\2', s)
    for pat, rep in FIX:
        s = re.sub(pat, rep, s)
    s = s.replace('Arriba de ', 'Por encima de ').replace('arriba de ', 'por encima de ').replace('mouse', 'ratón')
    return s
