# La app usa WAL: los datos viven en events.db-wal hasta que se fusionan. Si se siembra
# solo el archivo principal, se pierde lo que estaba en el WAL (los calendarios del usuario).
import sqlite3
import sys

ruta = sys.argv[1]
conexion = sqlite3.connect(ruta)
conexion.execute("PRAGMA wal_checkpoint(TRUNCATE)")
conexion.commit()
tablas = [f[0] for f in conexion.execute("select name from sqlite_master where type='table'")]
print("tablas:", len(tablas))
for fila in conexion.execute("select id,title from event_types"):
    print("  calendario:", fila)
print("eventos:", conexion.execute("select count(*) from events").fetchone()[0])
conexion.close()
