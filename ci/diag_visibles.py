# Muestra que calendarios tiene marcados la app como visibles. Sin eso no se ve nada,
# aunque los eventos esten en la base.
import re
import sys

texto = open(sys.argv[1], encoding="utf-8").read()
m = re.search(r'<set name="display_event_types">(.*?)</set>', texto, re.S)
if m:
    print("display_event_types:", re.findall(r"<string>(.*?)</string>", m.group(1)))
else:
    print("display_event_types: NO HAY (la app los da todos por visibles)")
