import sqlite3, sys

db = sqlite3.connect(sys.argv[1])
print("eventos:", db.execute("select count(*) from events").fetchone()[0])
for fila in db.execute("select id, substr(title,1,60), last_updated from events order by id desc limit 3"):
    print("  id=%s titulo=%s actualizado=%s" % fila)
