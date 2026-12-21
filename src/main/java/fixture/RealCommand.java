package fixture;
import java.util.*;

/** Closed CLI grammar. No arbitrary URL, DB path, review pin, or enabling argument. */
final class RealCommand {
 enum Mode { INIT, REVIEW, PREVIEW, COLLECT, VIEW }
 record Command(Mode mode,String source){}
 private RealCommand(){}
 static Command parse(String[] args){
  Map<String,String> values=new HashMap<>();for(String a:args){if(a==null||!a.matches("--real\\.(mode|source)=[A-Za-z0-9-]+"))throw new IllegalArgumentException("REAL_CLI_INVALID");var p=a.substring(7).split("=",2);if(values.putIfAbsent(p[0],p[1])!=null)throw new IllegalArgumentException("REAL_CLI_INVALID");}
  String m=values.get("mode");if(m==null)throw new IllegalArgumentException("REAL_CLI_INVALID");Mode mode=switch(m){case "init"->Mode.INIT;case "review"->Mode.REVIEW;case "preview"->Mode.PREVIEW;case "collect"->Mode.COLLECT;case "view"->Mode.VIEW;default->throw new IllegalArgumentException("REAL_CLI_INVALID");};
  String source=values.get("source");RealSourceCatalog.require(source);if(mode==Mode.PREVIEW&&!"SRC-01".equals(source))throw new IllegalArgumentException("PREVIEW_FIRST_SOURCE_ONLY");return new Command(mode,source);
 }
 static void requireEntry(Command c){switch(c.mode()){
  case INIT,REVIEW -> RealExecutionGate.require(c.source(),RealExecutionGate.Action.STORE);
  case PREVIEW -> {RealExecutionGate.require(c.source(),RealExecutionGate.Action.FETCH);RealExecutionGate.require(c.source(),RealExecutionGate.Action.PREVIEW);}
  case COLLECT -> {RealExecutionGate.require(c.source(),RealExecutionGate.Action.FETCH);RealExecutionGate.require(c.source(),RealExecutionGate.Action.STORE);}
  case VIEW -> RealExecutionGate.require(c.source(),RealExecutionGate.Action.SERVE);
 }}
}
