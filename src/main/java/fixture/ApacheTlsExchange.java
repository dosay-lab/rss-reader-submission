package fixture;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import javax.net.ssl.*;
import org.apache.hc.client5.http.io.ManagedHttpClientConnection;
import org.apache.hc.core5.http.*;
import org.apache.hc.core5.http.config.Http1Config;
import org.apache.hc.core5.http.message.BasicClassicHttpRequest;
import org.apache.hc.core5.util.Timeout;

/** Shared TCP/TLS/Apache mechanism; no application, CLI or HTTP entry.
 * Production callers must authorize the fixed route in RealApacheTransport.
 * Tests call this same mechanism with numeric loopback and a test-only SSLContext.
 * No name resolution, proxy lookup, redirect, retry, decompression or close-time drain.
 */
final class ApacheTlsExchange implements RealHttpTransport.Channel {
 private static final AtomicLong IDS=new AtomicLong();
 private final URI feed;
 private final InetSocketAddress remote;
 private final Socket raw=new Socket(Proxy.NO_PROXY);
 private final ScheduledExecutorService timer=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"real-http-deadline-"+IDS.incrementAndGet());t.setDaemon(true);return t;});
 private ScheduledFuture<?> total,connect;
 private SSLSocket tls;
 private ManagedHttpClientConnection connection;
 private RealHttpTransport.Peer initialPeer;
 private boolean sent,closed;
 private ApacheTlsExchange(URI feed,InetSocketAddress remote){this.feed=feed;this.remote=remote;}
 static ApacheTlsExchange open(URI feed,InetSocketAddress remote,SSLContext context,int connectMillis,RealHttpTransport.Deadline deadline)throws IOException{
  if(feed==null||!"https".equals(feed.getScheme())||feed.getHost()==null||feed.getRawUserInfo()!=null||feed.getRawQuery()!=null||feed.getRawFragment()!=null||feed.getPort()!=-1||feed.getRawPath()==null||!feed.getRawPath().startsWith("/")||remote==null||remote.isUnresolved()||context==null||connectMillis<1||connectMillis>5000)throw new IOException("EXCHANGE_ARGUMENT_INVALID");
  var x=new ApacheTlsExchange(feed,remote);
  try{x.establish(context,connectMillis,deadline);return x;}
  catch(Exception e){IOException failure=e instanceof IOException io?io:new IOException("CONNECT_OR_TLS_STOP",e);try{x.close();}catch(Exception close){failure.addSuppressed(close);}throw failure;}
 }
 private void establish(SSLContext context,int connectMillis,RealHttpTransport.Deadline deadline)throws Exception{
  total=timer.schedule(this::closeRaw,deadline.remainingMillis(),TimeUnit.MILLISECONDS);
  connect=timer.schedule(this::closeRaw,Math.min(connectMillis,deadline.remainingMillis()),TimeUnit.MILLISECONDS);
  raw.connect(remote,Math.min(connectMillis,deadline.remainingMillis()));raw.setSoTimeout(Math.min(connectMillis,deadline.remainingMillis()));
  if(!remote.equals(raw.getRemoteSocketAddress()))throw new IOException("PEER_MISMATCH");
  String host=feed.getHost();tls=(SSLSocket)context.getSocketFactory().createSocket(raw,host,remote.getPort(),true);tls.setUseClientMode(true);
  var parameters=tls.getSSLParameters();parameters.setEndpointIdentificationAlgorithm("HTTPS");parameters.setServerNames(List.of(new SNIHostName(host)));parameters.setApplicationProtocols(new String[]{"http/1.1"});
  parameters.setProtocols(Arrays.stream(tls.getEnabledProtocols()).filter(p->p.equals("TLSv1.3")||p.equals("TLSv1.2")).toArray(String[]::new));tls.setSSLParameters(parameters);
  tls.setSoTimeout(Math.min(connectMillis,deadline.remainingMillis()));tls.startHandshake();
  var session=tls.getSession();session.getPeerCertificates();
  if(!session.isValid()||!host.equals(session.getPeerHost())||!Set.of("TLSv1.2","TLSv1.3").contains(session.getProtocol())||!Set.of("","http/1.1").contains(tls.getApplicationProtocol()))throw new IOException("TLS_UNVERIFIED");
  connect.cancel(false);deadline.remainingMillis();
  var config=Http1Config.custom().setVersion(HttpVersion.HTTP_1_1).setMaxLineLength(4096).setMaxHeaderCount(64).setMaxEmptyLineCount(1).build();
  var bound=new StrictChunkConnection(config);bound.bind(tls);connection=bound;initialPeer=observePeer();
 }
 private RealHttpTransport.Peer observePeer()throws IOException{
  if(closed||raw.isClosed()||connection==null||!(connection.getRemoteAddress() instanceof InetSocketAddress observed)||observed.isUnresolved()||!remote.equals(observed)||!observed.equals(raw.getRemoteSocketAddress())||connection.getSSLSession()==null)throw new IOException("PEER_MISMATCH");
  var session=tls.getSession();if(!session.isValid()||!feed.getHost().equals(session.getPeerHost()))throw new IOException("TLS_UNVERIFIED");session.getPeerCertificates();
  // Hostname verification was enabled before the successful JSSE handshake.
  return new RealHttpTransport.Peer(new RealHttpTransport.Address(observed.getAddress().getAddress()),observed.getPort(),session.getPeerHost(),true,true);
 }
 public RealHttpTransport.Peer peer()throws IOException{var p=observePeer();if(!p.equals(initialPeer))throw new IOException("PEER_MISMATCH");return p;}
 public RealHttpTransport.Reply get(RealHttpTransport.Deadline deadline)throws IOException{
  if(sent||closed)throw new IOException("SINGLE_REQUEST_ONLY");sent=true;peer();connection.setSocketTimeout(Timeout.ofMilliseconds(deadline.remainingMillis()));
  var request=new BasicClassicHttpRequest("GET",feed.getRawPath());request.setVersion(HttpVersion.HTTP_1_1);request.setHeader("Host",feed.getHost());request.setHeader("Accept","application/rss+xml, application/rdf+xml, application/xml, text/xml");request.setHeader("Accept-Encoding","identity");request.setHeader("Connection","close");request.setHeader("User-Agent","RSS-Reader-School-Project/0.7");
  try{
   connection.sendRequestHeader(request);connection.flush();var response=connection.receiveResponseHeader();deadline.remainingMillis();
   Map<String,List<String>> headers=new LinkedHashMap<>();for(Header h:response.getHeaders())headers.computeIfAbsent(h.getName(),k->new ArrayList<>()).add(h.getValue());
   RealHttpTransport.validateReply(feed,new RealHttpTransport.Reply(feed,response.getCode(),headers,null));
   connection.receiveResponseEntity(response);HttpEntity entity=response.getEntity();if(entity==null)throw new IOException("RESPONSE_ENTITY_MISSING");InputStream stream=entity.getContent();
   RealHttpTransport.Body body=new RealHttpTransport.Body(){
    public int read(byte[] dest,int length,int timeoutMillis)throws IOException{if(closed||raw.isClosed())throw new IOException("CONNECTION_CLOSED");connection.setSocketTimeout(Timeout.ofMilliseconds(Math.min(timeoutMillis,deadline.remainingMillis())));return stream.read(dest,0,length);}
    public void close()throws IOException{ApacheTlsExchange.this.close();}
   };return new RealHttpTransport.Reply(feed,response.getCode(),headers,body);
  }catch(HttpException e){throw new IOException("HTTP_PROTOCOL_STOP",e);}
 }
 private void closeRaw(){try{raw.close();}catch(IOException ignored){}}
 public synchronized void close()throws IOException{
  if(closed)return;closed=true;closeRaw();if(total!=null)total.cancel(false);if(connect!=null)connect.cancel(false);timer.shutdownNow();IOException failure=null;
  try{if(connection!=null)connection.close();}catch(IOException e){failure=e;}
  try{if(tls!=null)tls.close();}catch(IOException e){if(failure==null)failure=e;else failure.addSuppressed(e);}
  try{if(!timer.awaitTermination(500,TimeUnit.MILLISECONDS)){IOException e=new IOException("DEADLINE_WORKER_NOT_TERMINATED");if(failure==null)failure=e;else failure.addSuppressed(e);}}
  catch(InterruptedException e){Thread.currentThread().interrupt();IOException io=new IOException("CLOSE_INTERRUPTED",e);if(failure==null)failure=io;else failure.addSuppressed(io);}
  if(failure!=null)throw failure;
 }
 boolean resourcesReleased(){return closed&&raw.isClosed()&&(tls==null||tls.isClosed())&&(connection==null||!connection.isOpen())&&timer.isTerminated();}
}
