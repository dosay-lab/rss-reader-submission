package fixture;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
/** Full private logical snapshot, independent of MVStore binary layout. Never opens a running DB. */
public final class SubmissionSnapshotCheck {
 public static void main(String[] args)throws Exception{
  if(args.length!=2||!Set.of("baseline","verify").contains(args[0]))throw new IllegalArgumentException();Path file=Path.of(args[1]);StringBuilder content=new StringBuilder();
  try(var self=new SubmissionStore(Path.of("").toAbsolutePath().normalize(),false)){content.append(self.snapshot());}
  if(Files.exists(Path.of("integrated-data"))){try(var real=IntegratedStore.session(SubmissionMain.realContext(),IntegratedAuthority.Action.VIEW)){content.append("\nREAL\n").append(real.confirm());var in=real.readInput();content.append("\nELIGIBLE\n").append(RealReadModel.project(in.snapshot(),in.review(),in.now()).eligible());}}
  String s=content.toString();if(args[0].equals("baseline"))Files.writeString(file,s,StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);else if(!Files.readString(file,StandardCharsets.UTF_8).equals(s))throw new AssertionError("SUBMISSION_LOGICAL_PERSISTENCE_MISMATCH");
  System.out.println("SUBMISSION_LOGICAL_SNAPSHOT "+args[0]+" PASS (private full rows; no browser claim)");
 }
}
