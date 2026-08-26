import urllib.request, json
BASE='http://localhost:8080'
print('GET /workflow/agents/config')
print(urllib.request.urlopen(BASE+'/workflow/agents/config').read().decode())
print('\nGET /workflow/by-context?workspaceId=1&requirementId=1')
try:
    print(urllib.request.urlopen(BASE+"/workflow/by-context?workspaceId=1&requirementId=1").read().decode())
except Exception as e:
    print('by-context error:', type(e), e)
for i in range(1,11):
    try:
        print(f'\nGET /workflow/agent-output agent {i}')
        txt = urllib.request.urlopen(BASE+f"/workflow/agent-output?agentNumber={i}&workspaceId=1&requirementId=1", timeout=5).read().decode()
        print(txt[:1000])
    except Exception as e:
        print('ERROR agent', i, type(e), e)
