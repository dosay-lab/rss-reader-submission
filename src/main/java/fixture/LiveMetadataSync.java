package fixture;

import java.time.Instant;
import java.util.*;

/** Explicit CLI local-only import; failures per source preserve previously saved rows. */
final class LiveMetadataSync {
 record Line(String source,String outcome,int accepted,int held,int duplicate,String error) {}
 private LiveMetadataSync(){}
 static List<Line> refresh(LiveMetadataStore store,LiveFeedReader.Receiver transport)throws Exception {
  List<Line> lines=new ArrayList<>();
  for(var source:RealSourceCatalog.all()) {
   LiveFeedReader.Result parsed;
   try {
    parsed=LiveFeedReader.read(source.id(),transport);
   }catch(Exception e){
    String reason="UNAVAILABLE";
    if(e instanceof java.net.UnknownHostException)reason="DNS_UNAVAILABLE";
    else if(e instanceof java.net.SocketTimeoutException)reason="NETWORK_TIMEOUT";
    else if(e instanceof java.io.IOException)reason="TRANSPORT_OR_FEED_REJECTED";
    else if(e instanceof IllegalArgumentException)reason="FEED_METADATA_HELD";
    // A failed fetch cannot revoke already verified stored rows; keep previous values.
    store.failed(source.id(),reason);
    lines.add(new Line(source.id(),"HELD",0,0,0,reason));
    continue;
   }
   // DB or commit-unknown errors must stop. Never disguise them as a failed HTTP fetch.
   store.commit(source.id(),parsed);
   lines.add(new Line(source.id(),"FETCHED",parsed.accepted().size(),parsed.held(),parsed.duplicates(),""));
  }
  return List.copyOf(lines);
 }
}
