package fixture;
import java.util.*;
/** Explicit GET-only UI boundary; no input-file, authority, classification or DB write method. */
public interface IntegratedReadApi {
 RealReadEndpoint.Response sources(Map<String,List<String>> query);
 RealReadEndpoint.Response articles(Map<String,List<String>> query);
 RealReadEndpoint.Response genres(Map<String,List<String>> query);
 RealReadEndpoint.Response explore(Map<String,List<String>> query);
}
