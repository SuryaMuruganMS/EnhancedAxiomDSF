import sqlite3,os
DB=r'C:/Users/KING/Documents/Present_AxiomDSF/AxiomDSF/data/axiomdsf.db'
con=sqlite3.connect(DB)
cur=con.cursor()
print('DB:',DB)
# show workflow table columns
cur.execute("PRAGMA table_info('workflow')")
cols=cur.fetchall()
print('workflow cols:',cols)
rows=cur.execute("SELECT id,sequence_number,agent_name,workspace_id,requirement_id,state,input_file_path,output_file_path FROM workflow WHERE workspace_id=1 AND requirement_id=1").fetchall()
print('existing rows:',rows)
con.close()
