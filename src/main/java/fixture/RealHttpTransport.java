package fixture;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

/** D-043 candidate coordinator. NO production DNS or socket adapter is installed.
 * Adapter evidence/flags are contracts, not proof of real DNS/TLS/cancellation.
 * The only RealFeedInput entry is receive(), which is still fail-closed.
 */
final class RealHttpTransport implements RealFeedInput.VerifiedTransport {
 static final int MAX_BODY=2_097_152, MAX_DNS_ANSWERS=32, MAX_HEADERS=64, MAX_HEADER_BYTES=16_384;
 static final long CONNECT_NS=TimeUnit.SECONDS.toNanos(5), TOTAL_NS=TimeUnit.SECONDS.toNanos(15);
 private static final AtomicBoolean ACTIVE=new AtomicBoolean();
 static final class Rejected extends IOException { Rejected(String code){super(code);} }
 private static Rejected reject(String code){return new Rejected(code);}

 /** Raw address bytes: no DNS conversion or IPv4-mapped IPv6 normalization. */
 static final class Address {
  private final byte[] bytes;
  Address(byte[] value){if(value==null||(value.length!=4&&value.length!=16))throw new IllegalArgumentException("ADDRESS_SHAPE");bytes=value.clone();}
  byte[] bytes(){return bytes.clone();}
  public boolean equals(Object other){return other instanceof Address a&&Arrays.equals(bytes,a.bytes);}
  public int hashCode(){return Arrays.hashCode(bytes);}
 }
 /** Conservative candidate public-address policy. Not a complete external-routing guarantee.
  * In particular the production environment must still prove peer agreement and approved egress.
  */
 static boolean publicAddress(Address address){
  if(address==null)return false;
  byte[] b=address.bytes();int a=b[0]&255,c=b[1]&255,d=b[2]&255;
  if(b.length==4){
   return !(a==0||a==10||a==127||a>=224||
    (a==100&&c>=64&&c<=127)||(a==169&&c==254)||(a==172&&c>=16&&c<=31)||
    (a==192&&(c==168||(c==0&&(d==0||d==2))||(c==88&&d==99)||(c==31&&d==196)||(c==52&&d==193)||(c==175&&d==48)))||
    (a==198&&(c==18||c==19||(c==51&&d==100)))||(a==203&&c==0&&d==113));
  }
  // Only ordinary global-unicast range; excludes mapped, NAT64, ULA, link-local, multicast and reserved ranges.
  if((a&0xe0)!=0x20)return false;
  int fourth=b[3]&255;
  return !((a==0x20&&c==0x01&&(d<=1||(d==0x0d&&fourth==0xb8)))||
   (a==0x20&&c==0x02)||(a==0x3f&&c==0xff&&(d&0xf0)==0)||
   (a==0x26&&c==0x20&&d==0&&fourth==0x4f&&(b[4]&255)==0x80&&(b[5]&255)==0));
 }
 static RealSourceCatalog.Source requireFixed(URI feed)throws Rejected{
  if(feed==null)throw reject("FEED_NOT_REGISTERED");
  return RealSourceCatalog.all().stream().filter(s->s.feed().toString().equals(feed.toString())).findFirst()
   .orElseThrow(()->reject("FEED_NOT_REGISTERED"));
 }
 record Route(URI feed,Address selected,List<Address> all){Route{all=List.copyOf(all);}}
 static Route route(URI feed,List<Address> answers)throws Rejected{
  requireFixed(feed);
  if(answers==null||answers.isEmpty()||answers.size()>MAX_DNS_ANSWERS)throw reject("DNS_ANSWER_UNUSABLE");
  // Check every address before choosing any. No fallback on connection failure.
  var copy=new ArrayList<Address>();for(Address a:answers){if(!publicAddress(a))throw reject("DNS_ADDRESS_DENIED");copy.add(a);}
  return new Route(feed,copy.getFirst(),copy);
 }
 static final class Deadline {
  private final LongSupplier clock; private final long start;
  Deadline(LongSupplier clock){this.clock=Objects.requireNonNull(clock);start=clock.getAsLong();}
  long now(){return clock.getAsLong();}
  long elapsed(long since)throws Rejected{long n=now()-since;if(n<0)throw reject("CLOCK_INVALID");return n;}
  int remainingMillis()throws Rejected{
   long left=TOTAL_NS-elapsed(start);if(left<=0)throw reject("TOTAL_DEADLINE");
   return (int)((left+999_999)/1_000_000);
  }
  int connectMillis()throws Rejected{return Math.min(5_000,remainingMillis());}
  void checkConnected(long since)throws Rejected{remainingMillis();if(elapsed(since)>=CONNECT_NS)throw reject("CONNECT_DEADLINE");}
 }
 /** Must implement cancellable DNS, including termination on deadline. No InetAddress fallback. */
 interface Resolver { List<Address> resolve(String fixedHost,Deadline deadline)throws IOException; }
 /** Must connect ONLY to selected address:443 with TLS hostname/certificate validation for feed host;
  * no second DNS lookup, proxy fallback, connection reuse, hidden retry or redirect.
  * Must terminate connect/handshake within the supplied time and absolute deadline.
  */
 interface Connector { Channel open(Route route,int connectMillis,Deadline deadline)throws IOException; }
 /** Real adapter must derive these observations from its actual connection, not from the requested route. */
 record Peer(Address address,int port,String authenticatedHost,boolean certificateVerified,boolean hostnameVerified){}
 interface Channel extends AutoCloseable {
  Peer peer()throws IOException;
  /** Single GET to route.feed; fixed headers only (Accept XML, Accept-Encoding identity).
   * No cookies, Authorization, caller headers, redirect/retry or automatic decompression.
   */
  Reply get(Deadline deadline)throws IOException;
  void close()throws IOException;
 }
 interface Body extends AutoCloseable {
  /** Read decoded HTTP framing, NOT decompressed content. Must enforce timeout and terminate I/O.
   * End of stream only after a valid complete message; chunk parser must verify terminator/trailers.
   */
  int read(byte[] dest,int length,int timeoutMillis)throws IOException;
  void close()throws IOException;
 }
 record Reply(URI effectiveUri,int status,Map<String,List<String>> headers,Body body){}
 private final Resolver resolver;private final Connector connector;private final LongSupplier clock;
 RealHttpTransport(Resolver resolver,Connector connector){this(resolver,connector,System::nanoTime);}
 RealHttpTransport(Resolver resolver,Connector connector,LongSupplier clock){this.resolver=Objects.requireNonNull(resolver);this.connector=Objects.requireNonNull(connector);this.clock=Objects.requireNonNull(clock);}
 @Override public byte[] receive(URI fixedFeed)throws IOException{
  var source=requireFixed(fixedFeed);
  RealExecutionGate.require(source.id(),RealExecutionGate.Action.FETCH);
  if(!ACTIVE.compareAndSet(false,true))throw reject("FETCH_IN_PROGRESS");
  try{return coordinate(fixedFeed,resolver,connector,clock);}finally{ACTIVE.set(false);}
 }
 /** Adapter-independent coordinator; exercised ONLY with synthetic adapters in this version.
  * Does not independently authorize external operations. Never connect it to an unverified adapter.
  */
 static byte[] coordinate(URI fixedFeed,Resolver resolver,Connector connector,LongSupplier clock)throws IOException{
  var source=requireFixed(fixedFeed);var deadline=new Deadline(clock);
  deadline.remainingMillis();var answers=resolver.resolve(source.feed().getHost(),deadline);deadline.remainingMillis();
  Route route=route(source.feed(),answers);int connectMillis=deadline.connectMillis();long before=deadline.now();byte[] result;
  try(Channel channel=Objects.requireNonNull(connector.open(route,connectMillis,deadline))){
   deadline.checkConnected(before);verifyPeer(route,channel.peer());deadline.remainingMillis();
   Reply reply=channel.get(deadline);if(reply==null||reply.body()==null)throw reject("RESPONSE_UNUSABLE");
   try(Body body=reply.body()){
    deadline.remainingMillis();long declared=validateReply(source.feed(),reply);
    result=readBody(body,declared,deadline);
   }
  }
  deadline.remainingMillis();return result;
 }
 static void verifyPeer(Route route,Peer p)throws Rejected{
  if(p==null||!route.selected().equals(p.address())||!publicAddress(p.address())||p.port()!=443)throw reject("PEER_MISMATCH");
  if(!route.feed().getHost().equals(p.authenticatedHost())||!p.certificateVerified()||!p.hostnameVerified())throw reject("TLS_UNVERIFIED");
 }
 /** Bounded header contract. An actual adapter must ALSO bound raw header parsing and framing. */
 private static Map<String,List<String>> headers(Map<String,List<String>> input)throws Rejected{
  if(input==null)throw reject("HEADERS_INVALID");
  var normalized=new HashMap<String,List<String>>();int count=0;long bytes=0;
  for(var entry:input.entrySet()){
   String key=entry.getKey();List<String> values=entry.getValue();
   if(key==null||key.length()>128||!key.matches("[!#$%&'*+.^_`|~0-9A-Za-z-]+")||values==null||values.isEmpty())throw reject("HEADERS_INVALID");
   for(String value:values){
    if(++count>MAX_HEADERS||value==null||value.length()>MAX_HEADER_BYTES||value.chars().anyMatch(c->c<32||c>=127))throw reject("HEADERS_INVALID");
    bytes+=(long)key.length()+value.length()+4;if(bytes>MAX_HEADER_BYTES)throw reject("HEADERS_TOO_LARGE");
    normalized.computeIfAbsent(key.toLowerCase(Locale.ROOT),k->new ArrayList<>()).add(value.trim());
   }
  }
  return normalized;
 }
 private static String single(Map<String,List<String>> h,String name)throws Rejected{
  List<String> v=h.get(name);if(v==null)return null;if(v.size()!=1||v.getFirst().isEmpty())throw reject("HEADER_AMBIGUOUS");return v.getFirst();
 }
 static long validateReply(URI fixedFeed,Reply reply)throws Rejected{
  if(reply.effectiveUri()==null||!fixedFeed.toString().equals(reply.effectiveUri().toString()))throw reject("RESPONSE_URI_CHANGED");
  if(reply.status()>=300&&reply.status()<400&&reply.status()!=304)throw reject("REDIRECT_REJECTED");
  if(reply.status()!=200)throw reject("HTTP_STATUS_REJECTED");
  var h=headers(reply.headers());
  String enc=single(h,"content-encoding");if(enc!=null&&!enc.equalsIgnoreCase("identity"))throw reject("CONTENT_ENCODING_REJECTED");
  String type=single(h,"content-type");if(type==null||!type.toLowerCase(Locale.ROOT).matches("(application/(rss\\+xml|rdf\\+xml|xml)|text/xml)( *; *charset *= *(?:[a-z0-9._-]{1,40}|\"[a-z0-9._-]{1,40}\"))?"))throw reject("CONTENT_TYPE_REJECTED");
  String len=single(h,"content-length"),te=single(h,"transfer-encoding");
  if(te!=null){if(len!=null||!te.equalsIgnoreCase("chunked"))throw reject("FRAMING_REJECTED");return -1;}
  if(len==null||!len.matches("[0-9]{1,10}"))throw reject("FRAMING_REJECTED");
  long n=Long.parseLong(len);if(n>MAX_BODY)throw reject("BODY_TOO_LARGE");return n;
 }
 static byte[] readBody(Body body,long declared,Deadline deadline)throws IOException{
  ByteArrayOutputStream out=new ByteArrayOutputStream((int)(declared<0?8192:Math.min(declared,8192)));
  byte[] buffer=new byte[8192];
  while(true){
   int want=(int)Math.min(buffer.length,Math.min((long)MAX_BODY-out.size()+1,declared<0?Long.MAX_VALUE:declared-out.size()+1));
   int n=body.read(buffer,want,deadline.remainingMillis());deadline.remainingMillis();
   if(n==-1)break;
   if(n<=0||n>want)throw reject("BODY_READ_INVALID");
   if((long)out.size()+n>MAX_BODY)throw reject("BODY_TOO_LARGE");
   if(declared>=0&&(long)out.size()+n>declared)throw reject("BODY_LENGTH_MISMATCH");
   out.write(buffer,0,n);
  }
  if(declared>=0&&out.size()!=declared)throw reject("BODY_LENGTH_MISMATCH");
  return out.toByteArray();
 }
}
