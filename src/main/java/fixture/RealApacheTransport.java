package fixture;
import java.io.IOException;
import java.net.*;
import javax.net.ssl.*;

/** Production policy boundary: no local-test switch or caller-controlled bypass. */
final class RealApacheTransport implements RealHttpTransport.Connector {
 private static final boolean DIRECT_ROUTE_APPROVED=false;
 private static final RealHttpTransport.Resolver APPROVED_RESOLVER=null;
 private RealApacheTransport(){}
 static RealFeedInput.VerifiedTransport liveTransport(){
  if(APPROVED_RESOLVER==null||!DIRECT_ROUTE_APPROVED)throw new IllegalStateException("DNS_TERMINATION_OR_EGRESS_UNVERIFIED");
  return new RealHttpTransport(APPROVED_RESOLVER,new RealApacheTransport());
 }
 @Override public RealHttpTransport.Channel open(RealHttpTransport.Route route,int connectMillis,RealHttpTransport.Deadline deadline)throws IOException{
  var source=RealHttpTransport.requireFixed(route.feed());RealExecutionGate.require(source.id(),RealExecutionGate.Action.FETCH);
  if(!DIRECT_ROUTE_APPROVED||!RealHttpTransport.route(route.feed(),route.all()).equals(route))throw new IOException("DIRECT_ROUTE_UNVERIFIED");
  try{
   SSLContext context=SSLContext.getInstance("TLS");context.init(new KeyManager[0],null,null);
   var remote=new InetSocketAddress(InetAddress.getByAddress(route.selected().bytes()),443);
   var exchange=ApacheTlsExchange.open(route.feed(),remote,context,connectMillis,deadline);
   try{RealHttpTransport.verifyPeer(route,exchange.peer());}
   catch(Exception e){try{exchange.close();}catch(Exception close){e.addSuppressed(close);}throw e;}
   return new RealHttpTransport.Channel(){
    public RealHttpTransport.Peer peer()throws IOException{var p=exchange.peer();RealHttpTransport.verifyPeer(route,p);return p;}
    public RealHttpTransport.Reply get(RealHttpTransport.Deadline d)throws IOException{RealHttpTransport.verifyPeer(route,peer());return exchange.get(d);}
    public void close()throws IOException{exchange.close();}
   };
  }catch(IOException e){throw e;}catch(Exception e){throw new IOException("CONNECT_OR_TLS_STOP",e);}
 }
}
