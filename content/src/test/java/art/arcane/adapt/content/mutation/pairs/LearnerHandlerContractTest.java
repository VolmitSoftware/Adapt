package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.platform.event.LearnerRoutes.OptIn.Actor;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.IfTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.StatementTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreeScanner;
import org.junit.jupiter.api.Test;

import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** An opt-in must still match the method's own early exit. The engine cannot infer who owns an indirect hit. */
class LearnerHandlerContractTest {
  private static final Pattern GATE = Pattern.compile(
      "\\b(getActiveLevel|resolveMeleeContext|resolveAttackContext)\\((\\w+(?:\\.player\\(\\))?)(?:, [\\w.]+::\\w+)?\\)");

  @Test
  void eachOptInMatchesTheDirectParticipantItsHandlerChecks() throws IOException {
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    Set<Actor> seen = EnumSet.noneOf(Actor.class);
    Path root = Path.of("src/main/java/art/arcane/adapt/content/mutation/pairs");
    try (StandardJavaFileManager files = compiler.getStandardFileManager(null, null, null);
         Stream<Path> walk = Files.walk(root)) {
      List<Path> sources = walk.filter(path -> path.toString().endsWith(".java")).toList();
      List<Path> annotated = new java.util.ArrayList<>();
      for (Path path : sources) {
        if (Files.readString(path).contains("@LearnerOnly")) {
          annotated.add(path);
        }
      }
      JavacTask parser = (JavacTask) compiler.getTask(null, files, null, null, null, files.getJavaFileObjectsFromPaths(annotated));
      for (CompilationUnitTree file : parser.parse()) {
        new TreeScanner<Void, Void>() {
          @Override
          public Void visitMethod(MethodTree method, Void unused) {
            for (AnnotationTree tag : method.getModifiers().getAnnotations()) {
              if (tag.getAnnotationType().toString().equals("LearnerOnly")) {
                String role = tag.getArguments().getFirst().toString();
                Actor actor = Actor.valueOf(role.substring(role.lastIndexOf('.') + 1));
                check(file.getSourceFile().getName() + "#" + method.getName(), method, actor);
                seen.add(actor);
              }
            }
            return super.visitMethod(method, unused);
          }
        }.scan(file, null);
      }
    }
    assertThat(seen).containsExactlyInAnyOrder(Actor.values());
  }

  private static void check(String name, MethodTree method, Actor actor) {
    VariableTree event = method.getParameters().getFirst();
    String type = event.getType().toString();
    String parameter = event.getName().toString();
    switch (actor) {
      case DAMAGER -> assertThat(type).as(name).isEqualTo("EntityDamageByEntityEvent");
      case VICTIM -> assertThat(type).as(name).isIn("EntityDamageEvent", "EntityDamageByEntityEvent");
      case PLAYER -> assertThat(type).as(name).isIn("PlayerInteractEvent", "BlockBreakEvent");
    }
    String body = method.getBody().toString();
    Matcher gate = GATE.matcher(body);
    assertThat(gate.find()).as(name).isTrue();
    String before = body.substring(0, gate.start());
    String argument = gate.group(2);
    boolean context = !gate.group(1).equals("getActiveLevel");
    if (context) {
      assertThat(actor).as(name).isEqualTo(Actor.DAMAGER);
      assertThat(argument).as(name).isEqualTo(parameter);
    } else if (actor == Actor.PLAYER) {
      if (!argument.equals(parameter + ".player()")) {
        assertThat(before).as(name).contains("PlayerRef " + argument + " = " + parameter + ".player();");
      }
    } else {
      String participant = actor == Actor.DAMAGER ? ".damager()" : ".entity()";
      assertThat(before).as(name).contains(parameter + participant + " instanceof PlayerRef " + argument);
    }
    // A level check can be inline or assigned to a local. Only declarations and early returns may precede it.
    String tested = gate.group();
    List<? extends StatementTree> statements = method.getBody().getStatements();
    for (StatementTree statement : statements) {
      if (statement instanceof VariableTree variable) {
        if (variable.getInitializer().toString().equals(gate.group())) {
          tested = variable.getName().toString();
        }
        continue;
      }
      assertThat(statement).as(name).isInstanceOf(IfTree.class);
      IfTree branch = (IfTree) statement;
      assertThat(branch.getElseStatement()).as(name).isNull();
      String condition = branch.getCondition().toString();
      if (condition.contains(tested + (context ? " != null" : " > 0"))) {
        assertThat(statement).as(name).isSameAs(statements.getLast());
        assertThat(condition).as(name).doesNotContain("||");
        return;
      }
      assertThat(branch.getThenStatement().toString().replaceAll("\\s+", "")).as(name).isEqualTo("{return;}");
      if (condition.contains(tested + (context ? " == null" : " <= 0"))) {
        assertThat(condition).as(name).doesNotContain("&&");
        return;
      }
    }
    throw new AssertionError(name + " does not require an active level on this actor");
  }
}
