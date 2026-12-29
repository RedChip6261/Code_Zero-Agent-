"""Local WebSocket contract check. Never edits production sources or contacts Google."""
from pathlib import Path
import subprocess, os, json, base64, threading, tempfile, time
from websockets.sync.server import serve
from websockets.exceptions import ConnectionClosed
root=Path(__file__).resolve().parents[1]
src=root/'src/app/codezero/glide'
os.chdir(root)
def client(ws):
    init=json.loads(ws.recv(timeout=10))
    assert init['setup']['model']=='models/gemini-live-1'
    if 'key=reject' in ws.request.path:
        ws.send(json.dumps({'error':{'code':429}}))
        return
    assert 'key=test' in ws.request.path
    ws.send(b'{"setupComplete":{}}')
    assert json.loads(ws.recv())['realtimeInput']['text']=='YouTube ఓపెన్ చేయి'
    pcm=json.loads(ws.recv())['realtimeInput']['audio']
    assert len(base64.b64decode(pcm['data']))==2560
    assert json.loads(ws.recv())['realtimeInput']['video']['mimeType']=='image/jpeg'
    ws.send(json.dumps({'toolCall':{'functionCalls':[{'id':'S1','name':'phone','args':{'op':'open','text':'YouTube'}}]}}))
    response=json.loads(ws.recv())['toolResponse']['functionResponses'][0]
    assert response['id']=='S1' and response['response']['result']=='test receipt'
    ws.send(json.dumps({'serverContent':{'turnComplete':True}}))
    try:ws.recv(timeout=3)
    except ConnectionClosed:pass

with serve(client,"127.0.0.1",0) as server,tempfile.TemporaryDirectory() as name:
    d=Path(name)
    threading.Thread(target=server.serve_forever,daemon=True).start()
    # On the JVM use a test loop and swap just the server address in a disposable copy.
    live=(src/'Live.java').read_text()
    assert live.count('https://generativelanguage.googleapis.com/')==1
    (d/'Live.java').write_text(live.replace('https://generativelanguage.googleapis.com/',f'http://127.0.0.1:{server.socket.getsockname()[1]}/'))
    (d/'Handler.java').write_text("""package android.os; public class Handler {
      public Handler(Looper l){} public void post(Runnable r){r.run();}
      public void postDelayed(Runnable r,long delay){}
      public void removeCallbacksAndMessages(Object o){}
    }""")
    (d/'Looper.java').write_text('package android.os; public class Looper {public static Looper getMainLooper(){return new Looper();}}')
    (d/'Base64.java').write_text("""package android.util;public class Base64 {
      public static final int NO_WRAP=2;
      public static String encodeToString(byte[] b,int i,int n,int flags){
        return java.util.Base64.getEncoder().encodeToString(java.util.Arrays.copyOfRange(b,i,i+n));}
    }""")
    cp=os.pathsep.join(map(str,[d,*Path("libs").glob("*.jar"),Path('tests/json.jar')]))
    subprocess.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-cp',cp,'-d',d,*d.glob('*.java'),src/'Action.java',src/'Wire.java','tests/SocketCheck.java'],check=True)
    subprocess.run(['java','-cp',cp,'app.codezero.glideplus.SocketCheck'],check=True,timeout=30)
    server.shutdown()
