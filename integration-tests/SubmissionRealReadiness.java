package fixture;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
/** Read-only scope/hash preflight. A held source never authorizes another one. No PREVIEW output. */
public final class SubmissionRealReadiness {
 public static void main(String[] args)throws Exception{
  if(args.length!=1)throw new IllegalArgumentException();List<String> rows=new ArrayList<>();
  for(String id:List.of("SRC-01","SRC-02","SRC-03")){
   try{
    if(id.equals("SRC-02")&&D062Pins.MAP_APPROVAL==null)throw new IllegalStateException("EXACT_MAP_APPROVAL_PENDING");
    var ctx=IntegratedAuthority.load(false,id,IntegratedAuthority.Action.IMPORT);ctx.requireAction(IntegratedAuthority.Action.REVIEW);ctx.requireAction(IntegratedAuthority.Action.VIEW);ctx.input(IntegratedAuthority.Action.IMPORT);
    rows.add(id+"\tREADY");
   }catch(IllegalStateException|IllegalArgumentException|java.time.DateTimeException e){String code=e.getMessage();rows.add(id+"\tHELD\t"+(code!=null&&code.matches("[A-Z0-9_]+")?code:"AUTHORITY_NOT_CURRENT"));}
  }
  Files.writeString(Path.of(args[0]),String.join("\n",rows)+"\n",StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);for(String row:rows)System.out.println(row);
 }
}
