# Deja la app arrancando en vista de mes, que es donde se ven los partidos de golpe.
import re
import sys

ruta = sys.argv[1]
texto = open(ruta, encoding="utf-8").read()
if 'name="view"' in texto:
    texto = re.sub(r'<int name="view" value="\d+" />', '<int name="view" value="1" />', texto)
else:
    texto = texto.replace("</map>", '<int name="view" value="1" /></map>')
open(ruta, "w", encoding="utf-8").write(texto)
print("vista de arranque: mes")
