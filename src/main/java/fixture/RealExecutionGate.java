package fixture;

import java.util.*;

/** No live execution path is enabled in this derivative. Do not add a caller-controlled bypass. */
final class RealExecutionGate {
 enum Action { FETCH, PREVIEW, STORE, SERVE, PUBLISH }
 enum Decision { UNREVIEWED, ALLOWED, DENIED }
 record Status(String sourceId,Action action,Decision decision,List<String> blockers){Status{blockers=List.copyOf(blockers);}}
 private RealExecutionGate(){}
 static Status status(String sourceId,Action action){
  RealSourceCatalog.require(sourceId);Objects.requireNonNull(action);
  return new Status(sourceId,action,action==Action.PUBLISH?Decision.DENIED:Decision.UNREVIEWED,
      switch(action){
       case FETCH -> List.of("SCHOOL_EXECUTION_UNCONFIRMED","HTTP5_BUILD_UNVERIFIED","DNS_TERMINATION_UNVERIFIED","DIRECT_ROUTE_UNCONFIRMED","TRANSPORT_UNVERIFIED","SOURCE_FETCH_POLICY_UNREVIEWED");
       case PREVIEW -> List.of("INTERNAL_REVIEW_POLICY_UNREVIEWED","PRIVATE_REVIEW_OUTPUT_UNCONFIRMED","FETCH_LEDGER_UNVERIFIED");
       case STORE -> List.of("ISOLATED_REAL_DB_UNVERIFIED","REAL_REVIEW_DIGEST_UNCONFIGURED","SCHOOL_EXECUTION_UNCONFIRMED","SOURCE_STORAGE_POLICY_UNREVIEWED","ARTICLE_STORAGE_POLICY_UNREVIEWED");
       case SERVE -> List.of("REAL_REVIEW_DIGEST_AND_VIEW_RUNTIME_UNVERIFIED","SOURCE_SERVING_POLICY_UNREVIEWED","ARTICLE_SERVING_POLICY_UNREVIEWED");
       case PUBLISH -> List.of("PUBLICATION_NOT_APPROVED");
      });
 }
 static void require(String sourceId,Action action){Status s=status(sourceId,action);if(s.decision()!=Decision.ALLOWED||!s.blockers().isEmpty())throw new IllegalStateException("BLOCKED_"+action.name());}
}
