package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.platform.event.LearnerRoutes.OptIn.Actor;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.BindingPatternTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.CompoundAssignmentTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IfTree;
import com.sun.source.tree.InstanceOfTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.StatementTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.Tree.Kind;
import com.sun.source.tree.UnaryTree;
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
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** An opt-in must still match the method's own early exit. The engine cannot infer who owns an indirect hit. */
class LearnerHandlerContractTest {
  private static final Set<String> LEVELS = Set.of("getActiveLevel", "getActiveDamageLevel");
  private static final Set<String> CONTEXTS = Set.of("resolveMeleeContext", "resolveAttackContext");
  // A skipped handler never reaches these, so none may run before its level check.
  private static final Pattern CHANGES = Pattern.compile(
      "(add|put|remove|clear|close|poll|pop|push|offer|merge|compute|set|mark|unmark|spend|take|give|pay|charge|consume"
          + "|cancel|fire(?!Ticks)|play|run|start|stop|schedule|send|forget|drain|record|note|build|expire)([A-Z]\\w*)?");

  @Test
  void eachOptInMatchesTheDirectParticipantItsHandlerChecks() throws IOException {
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    Set<Actor> seen = EnumSet.noneOf(Actor.class);
    Path root = Path.of("src/main/java/art/arcane/adapt/content/mutation/pairs");
    try (StandardJavaFileManager files = compiler.getStandardFileManager(null, null, null);
         Stream<Path> walk = Files.walk(root)) {
      List<Path> sources = walk.filter(path -> path.toString().endsWith(".java")).toList();
      List<Path> annotated = new ArrayList<>();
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
                new Handler(file.getSourceFile().getName() + "#" + method.getName(), method, actor).check();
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

  private static final class Handler {
    private final String name;
    private final List<? extends StatementTree> statements;
    private final String participant;
    private final String event;
    private final Map<String, String> bound = new HashMap<>();
    private final Set<String> levels = new HashSet<>();
    private final Set<String> contexts = new HashSet<>();

    private Handler(String name, MethodTree method, Actor actor) {
      this.name = name;
      this.statements = method.getBody().getStatements();
      VariableTree parameter = method.getParameters().getFirst();
      this.event = parameter.getName().toString();
      String type = parameter.getType().toString();
      this.participant = event + switch (actor) {
        case DAMAGER -> {
          assertThat(type).as(name).isEqualTo("EntityDamageByEntityEvent");
          yield ".damager()";
        }
        case VICTIM -> {
          assertThat(type).as(name).isIn("EntityDamageEvent", "EntityDamageByEntityEvent");
          yield ".entity()";
        }
        case PLAYER -> {
          assertThat(type).as(name).isIn("PlayerInteractEvent", "BlockBreakEvent");
          yield ".player()";
        }
      };
    }

    /** Only reads, declarations and early returns may come before the level check, and nothing may run without it. */
    private void check() {
      for (StatementTree statement : statements) {
        if (statement instanceof VariableTree variable) {
          declare(variable);
          continue;
        }
        assertThat(statement).as(name).isInstanceOf(IfTree.class);
        IfTree branch = (IfTree) statement;
        assertThat(branch.getElseStatement()).as(name).isNull();
        boolean leaves = branch.getThenStatement().toString().replaceAll("\\s+", "").equals("{return;}");
        for (ExpressionTree operand : operands(branch.getCondition(), leaves ? Kind.CONDITIONAL_OR : Kind.CONDITIONAL_AND)) {
          if (requiresLevel(operand, leaves)) {
            assertThat(leaves || statement == statements.getLast()).as(name).isTrue();
            return;
          }
          onlyReads(operand);
        }
        assertThat(leaves).as(name + " acts before its level check").isTrue();
      }
      throw new AssertionError(name + " does not require an active level on this actor");
    }

    private void declare(VariableTree variable) {
      ExpressionTree value = variable.getInitializer();
      if (value == null) {
        return;
      }
      String local = variable.getName().toString();
      onlyReads(value);
      bound.put(local, value.toString());
      if (asks(value, LEVELS)) {
        levels.add(local);
      } else if (asks(value, CONTEXTS)) {
        contexts.add(local);
      }
    }

    private boolean requiresLevel(ExpressionTree operand, boolean leaves) {
      if (!(operand instanceof BinaryTree test)) {
        return false;
      }
      ExpressionTree asked = bare(test.getLeftOperand());
      String against = test.getRightOperand().toString();
      if (test.getKind() == (leaves ? Kind.LESS_THAN_EQUAL : Kind.GREATER_THAN) && against.equals("0")) {
        return levels.contains(asked.toString()) || asks(asked, LEVELS);
      }
      return test.getKind() == (leaves ? Kind.EQUAL_TO : Kind.NOT_EQUAL_TO) && against.equals("null")
          && (contexts.contains(asked.toString()) || asks(asked, CONTEXTS));
    }

    private boolean asks(ExpressionTree value, Set<String> questions) {
      if (!(value instanceof MethodInvocationTree call) || !questions.contains(call.getMethodSelect().toString())) {
        return false;
      }
      String subject = call.getArguments().getFirst().toString();
      // A melee or attack context always speaks for the damager.
      return questions == CONTEXTS
          ? subject.equals(event) && participant.endsWith(".damager()")
          : participant.equals(bound.getOrDefault(subject, subject));
    }

    private void onlyReads(Tree tree) {
      new TreeScanner<Void, Void>() {
        @Override
        public Void visitMethodInvocation(MethodInvocationTree call, Void unused) {
          ExpressionTree select = call.getMethodSelect();
          String called = select instanceof MemberSelectTree member ? member.getIdentifier().toString() : select.toString();
          assertThat(called).as(name).doesNotMatch(CHANGES);
          return super.visitMethodInvocation(call, unused);
        }

        @Override
        public Void visitInstanceOf(InstanceOfTree test, Void unused) {
          if (test.getPattern() instanceof BindingPatternTree pattern) {
            bound.put(pattern.getVariable().getName().toString(), bare(test.getExpression()).toString());
          }
          return super.visitInstanceOf(test, unused);
        }

        @Override
        public Void visitAssignment(AssignmentTree change, Void unused) {
          throw new AssertionError(name + " assigns before its level check: " + change);
        }

        @Override
        public Void visitCompoundAssignment(CompoundAssignmentTree change, Void unused) {
          throw new AssertionError(name + " assigns before its level check: " + change);
        }

        @Override
        public Void visitUnary(UnaryTree unary, Void unused) {
          assertThat(unary.getKind()).as(name).isNotIn(
              Kind.PREFIX_INCREMENT, Kind.PREFIX_DECREMENT, Kind.POSTFIX_INCREMENT, Kind.POSTFIX_DECREMENT);
          return super.visitUnary(unary, unused);
        }
      }.scan(tree, null);
    }

    private static List<ExpressionTree> operands(ExpressionTree condition, Kind joint) {
      ExpressionTree bare = bare(condition);
      if (bare instanceof BinaryTree pair && pair.getKind() == joint) {
        List<ExpressionTree> all = new ArrayList<>(operands(pair.getLeftOperand(), joint));
        all.addAll(operands(pair.getRightOperand(), joint));
        return all;
      }
      return List.of(bare);
    }

    private static ExpressionTree bare(ExpressionTree expression) {
      ExpressionTree inner = expression;
      while (inner instanceof ParenthesizedTree wrapped) {
        inner = wrapped.getExpression();
      }
      return inner;
    }
  }
}
