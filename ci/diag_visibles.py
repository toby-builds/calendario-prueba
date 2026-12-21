# Muestra que calendarios tiene marcados la app como visibles. Sin eso no se ve nada,
# aunque los eventos esten en la base.
import re
import sys

texto = open(sys.argv[1], encoding="utf-8").read()
m = re.search(r'<set name="display_calendars">(.*?)</set>', texto, re.S)
if m:
    print("display_calendars:", re.findall(r"<string>(.*?)</string>", m.group(1)))
else:
    print("display_calendars: NO HAY (la app los da todos por visibles)")
