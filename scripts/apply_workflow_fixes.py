import sqlite3, os, json, urllib.request, pathlib, datetime
DB = r'C:/Users/KING/Documents/Present_AxiomDSF/AxiomDSF/data/axiomdsf.db'
WORKSPACE_ID = 1
REQUIREMENT_ID = 1
WORKSPACE_DIR = r'C:/Users/KING/Documents/Present_AxiomDSF/AxiomDSF/workspaces/workspace-1_local-test-2'
API_AGENTS = 'http://localhost:8080/workflow/agents/config'

print('DB:', DB)
print('Workspace dir:', WORKSPACE_DIR)

# fetch agents config
agents = []
try:
    with urllib.request.urlopen(API_AGENTS, timeout=10) as resp:
        data = resp.read()
        try:
            j = json.loads(data)
            # handle both {'value': [...]} and direct list
            if isinstance(j, dict) and 'value' in j:
                agents = j['value']
            elif isinstance(j, list):
                agents = j
            else:
                print('Unexpected agents response format')
        except Exception as e:
            print('JSON parse error:', e)
except Exception as e:
    print('Could not fetch agents from API:', e)

# fallback: minimal agent list if API unavailable
if not agents:
    agents = [
        {'agentName':'RequirementAnalysisRefinementAgent','executionOrder':1},
        {'agentName':'HLSAgent','executionOrder':2},
        {'agentName':'HLDAgent','executionOrder':3},
        {'agentName':'UserStoryAgent','executionOrder':4},
        {'agentName':'TRReviewAgent','executionOrder':5},
        {'agentName':'LLDAgent','executionOrder':6},
        {'agentName':'TDDAgent','executionOrder':7},
        {'agentName':'CodingAgent','executionOrder':8},
        {'agentName':'StaticCodeAnalysisAgent','executionOrder':9},
        {'agentName':'SecurityAgent','executionOrder':10},
    ]

# open DB and inspect schema
con = sqlite3.connect(DB)
cur = con.cursor()
try:
    cur.execute("SELECT name, sql FROM sqlite_master WHERE type='table' AND name='workflow';")
    print('workflow table schema:')
    for row in cur.fetchall():
        print(row[1])
except Exception as e:
    print('Error reading sqlite_master:', e)

# helper to ensure file
for agent in agents:
    name = agent.get('agentName')
    seq = agent.get('executionOrder') or agent.get('sequenceNumber') or agent.get('order') or 0
    agent_dir = os.path.join(WORKSPACE_DIR, f"local-test-2_agents", name)
    os.makedirs(agent_dir, exist_ok=True)
    out_file = os.path.join(agent_dir, f"{name}_Output.md")
    input_file = os.path.join(agent_dir, f"{name}_Input.md")
    prompt_file = os.path.join(agent_dir, f"{name}_Prompt.md")
    if not os.path.exists(out_file):
        content = f"# {name} Mock Output\n\nThis mock output was generated to mark the agent as completed.\n\nGenerated: {datetime.datetime.now().isoformat()}\n\n**Source Prompt**: {prompt_file}\n"
        with open(out_file, 'w', encoding='utf-8') as f:
            f.write(content)
        print('Wrote', out_file)
    else:
        print('Exists', out_file)
    # ensure input file exists (may not be necessary)
    if not os.path.exists(input_file):
        with open(input_file, 'w', encoding='utf-8') as f:
            f.write(f"{name} input placeholder\n")

# Now update/insert workflow records
for agent in agents:
    name = agent.get('agentName')
    seq = agent.get('executionOrder') or agent.get('sequenceNumber') or 0
    out_file_rel = os.path.relpath(os.path.join(WORKSPACE_DIR, f"local-test-2_agents", name, f"{name}_Output.md"), os.getcwd())
    out_file_abs = os.path.join('workspaces', 'workspace-1_local-test-2', f"local-test-2_agents/{name}/{name}_Output.md").replace('\\','\\\\')
    input_file_rel = os.path.join('workspaces', 'workspace-1_local-test-2', f"local-test-2_agents/{name}/{name}_Input.md").replace('\\','\\\\')
    # check existing
    cur.execute('SELECT id FROM workflow WHERE workspace_id=? AND requirement_id=? AND sequence_number=?', (WORKSPACE_ID, REQUIREMENT_ID, seq))
    row = cur.fetchone()
    now = datetime.datetime.now().isoformat()
    if row:
        wid = row[0]
        cur.execute('UPDATE workflow SET state=?, output_file_path=?, input_file_path=?, completion_status=?, output_wiki_url=? WHERE id=?', ('COMPLETED', out_file_abs, input_file_rel, 1, None, wid))
        print('Updated workflow id', wid, '-> COMPLETED')
    else:
        # insert minimal row - need to know necessary columns; attempt to insert common columns
        try:
            cur.execute('''INSERT INTO workflow (workspace_id, requirement_id, sequence_number, agent_name, state, input_file_path, output_file_path, created_at, completion_status)
                        VALUES (?,?,?,?,?,?,?,?,?)''', (WORKSPACE_ID, REQUIREMENT_ID, seq, name, 'COMPLETED', input_file_rel, out_file_abs, now, 1))
            print('Inserted workflow for', name)
        except Exception as e:
            print('Insert failed for', name, e)

con.commit()
con.close()
print('Done')
