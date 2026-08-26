import sqlite3, pprint
DB=r'C:/Users/KING/Documents/Present_AxiomDSF/AxiomDSF/data/axiomdsf.db'
con=sqlite3.connect(DB)
con.row_factory = sqlite3.Row
cur=con.cursor()
rows = cur.execute("SELECT * FROM workflow WHERE workspace_id=1 AND requirement_id=1 ORDER BY sequence_number").fetchall()
print('count:', len(rows))
for r in rows:
    d = dict(r)
    print('---')
    pprint.pprint(d)
con.close()
