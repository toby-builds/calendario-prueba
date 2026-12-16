"""Cuenta una consulta y falla si no da lo que se espera (>=1 por defecto).

Uso: python3 ci/contar.py <base.db> "<sql>" <etiqueta> [minimo]
"""
import sqlite3
import sys

ruta, sql, etiqueta = sys.argv[1], sys.argv[2], sys.argv[3]
minimo = int(sys.argv[4]) if len(sys.argv) > 4 else 1
c = sqlite3.connect(ruta)
n = c.execute(sql).fetchone()[0]
print(f"{etiqueta}={n}")
if n < minimo:
    print(f"FALLO: {etiqueta} salio {n}, se esperaba al menos {minimo}")
    sys.exit(1)
print(f"OK: {etiqueta}")
