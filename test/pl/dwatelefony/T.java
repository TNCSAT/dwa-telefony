package pl.dwatelefony;
import com.sun.net.httpserver.*; import java.net.*; import java.util.*; import java.util.concurrent.*; import java.util.concurrent.atomic.*;
public class T {
  static void ok(boolean b,String n){ System.out.println((b?"OK   ":"FAIL ")+n); if(!b) System.exit(1);}
  public static void main(String[] a) throws Exception {
    String code=Crypto.newCode();
    ok(code.equals(Crypto.normalize(code.toLowerCase().replace("-"," "))),"kod: normalizacja");
    ok(Crypto.normalize(code.substring(1))==null && Crypto.normalize(code+"A")==null && Crypto.normalize("O"+code.substring(1))==null,"kod: bledne odrzucone");
    ok(Crypto.topic(code).matches("[-_A-Za-z0-9]{1,64}"),"kanal: dozwolone znaki");
    Msg m=new Msg(); m.type=Msg.RING; m.number="+48123456789"; m.contact="Żaneta"; m.ts=5; m.text="ą".repeat(500); m.nonce=Crypto.nonce();
    String e=Crypto.encrypt(code,m.pack());
    ok(e.length()<4096,"najdluzsza wiadomosc: "+e.length()+" B");
    ok(!new String(Base64.getDecoder().decode(e),"ISO-8859-1").contains("48123456789"),"numer nie jest jawny");
    ok(!e.equals(Crypto.encrypt(code,m.pack())),"losowe IV");
    byte[] t=Base64.getDecoder().decode(e); t[40]^=1; boolean bad=false; try{Crypto.decrypt(code,Base64.getEncoder().encodeToString(t));}catch(java.security.GeneralSecurityException x){bad=true;} ok(bad,"zmieniona tresc odrzucona");
    bad=false; try{Crypto.decrypt(Crypto.newCode(),e);}catch(java.security.GeneralSecurityException x){bad=true;} ok(bad,"inny kod nie odszyfruje");
    BlockingQueue<String> q=new LinkedBlockingQueue<>(); AtomicInteger fails=new AtomicInteger(1);
    HttpServer s=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0); s.setExecutor(Executors.newCachedThreadPool());
    s.createContext("/",x->{ if(x.getRequestMethod().equals("POST")){ String b=new String(x.getRequestBody().readAllBytes()); int r=fails.getAndDecrement()>0?503:200; if(r==200)q.add(b); x.sendResponseHeaders(r,-1); x.close(); }
      else { x.sendResponseHeaders(200,0); try{ x.getResponseBody().write("open\n".getBytes()); x.getResponseBody().flush(); while(true){ x.getResponseBody().write((q.take()+"\n").getBytes()); x.getResponseBody().flush(); } }catch(Exception z){} } });
    s.start(); String u="http://127.0.0.1:"+s.getAddress().getPort(); String top=Crypto.topic(code);
    CountDownLatch open=new CountDownLatch(1); BlockingQueue<Msg> got=new LinkedBlockingQueue<>(); AtomicReference<HttpURLConnection> ref=new AtomicReference<>(); AtomicBoolean ended=new AtomicBoolean();
    Thread th=new Thread(()->{ try{ Net.stream(u,top,0,ref,l->{ if(l.equals("open"))open.countDown(); else try{got.add(Msg.unpack(Crypto.decrypt(code,l)));}catch(Exception z){z.printStackTrace();} }); }catch(Exception z){} ended.set(true);}); th.start();
    open.await(); long t0=System.nanoTime(); Net.post(u,top,e); Msg r=got.poll(3,TimeUnit.SECONDS);
    ok(r!=null&&r.caller().equals("Żaneta (+48123456789)")&&r.text.equals(m.text),"A->serwer->B, z ponowieniem po bledzie 503");
    ref.get().disconnect(); th.join(4000); ok(ended.get(),"rozlaczenie przerywa nasluch"); System.exit(0);
  } }
