package fixture;

import java.net.URI;
import java.util.*;

/** Boundary reserved for a future verified transport. Never called by fixture runner. */
final class RealFeedInput {
 @FunctionalInterface interface VerifiedTransport {
  byte[] receive(URI fixedFeed)throws Exception;
 }
 private RealFeedInput(){}
 static RealFeedParser.Preview fetch(String sourceId,VerifiedTransport transport)throws Exception{
  var source=RealSourceCatalog.require(sourceId);
  RealExecutionGate.require(sourceId,RealExecutionGate.Action.FETCH); // currently always stops, before any I/O
  return RealFeedParser.parse(sourceId,Objects.requireNonNull(transport).receive(source.feed()));
 }
 /** Conversion is intentionally blocked even if parsing succeeded: source and article rights not reviewed. */
 static List<ParsedArticle> storageCandidates(String sourceId,RealFeedParser.Preview preview){
  RealExecutionGate.require(sourceId,RealExecutionGate.Action.STORE);
  throw new IllegalStateException("ARTICLE_POLICY_AND_REAL_PERSISTENCE_NOT_IMPLEMENTED");
 }
}
