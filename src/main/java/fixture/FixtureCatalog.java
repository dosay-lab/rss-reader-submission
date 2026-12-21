package fixture;
import java.util.*;
import org.springframework.stereotype.Component;
@Component
public class FixtureCatalog {
 public static final String VERSION="fixture-v1";
 public static final String BASE="http://127.0.0.1:18085";
 public static final Set<String> IDS=Set.of("A","B");
 static final Map<String,String> FILES=Map.of("a-initial","a-initial.xml","a-updated","a-updated.xml","a-empty","a-empty.xml","a-invalid","a-invalid.xml","b-initial","b-initial.xml","conflict","a-conflict.xml","rollback","a-updated.xml");
 static final Map<String,String> P2_FILES=Map.of("p2-a-initial","p2-a-initial.xml","p2-a-updated","p2-a-updated.xml","p2-b-initial","p2-b-initial.xml");
 public String file(String action){String f=P2_FILES.getOrDefault(action,FILES.get(action));if(f==null)throw new IllegalArgumentException("UNKNOWN_FIXTURE");return f;}
 public static String original(String source,String external){if(!IDS.contains(source)||!Set.of(source+"-001",source+"-002").contains(external))throw new IllegalArgumentException("UNAPPROVED_ORIGINAL");return "/originals/"+external+".html";}
}
