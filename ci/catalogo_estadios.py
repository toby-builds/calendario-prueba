# Saca del CSV de equipos el mapa "estadios" del catalogo del servidor (catalogo.json).
# Uso: python3 ci/catalogo_estadios.py > estadios.json
import csv, json, sys

filas = {}
with open('datos/equipos.csv', encoding='utf-8') as f:
    for fila in csv.DictReader(f):
        estadio = (fila['estadio_y_ciudad'] or '').strip()
        if estadio:
            filas[fila['clave']] = estadio

json.dump(filas, sys.stdout, ensure_ascii=False, indent=1, sort_keys=True)
sys.stdout.write('\n')
