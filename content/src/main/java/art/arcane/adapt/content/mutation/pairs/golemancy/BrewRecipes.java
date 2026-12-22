package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The vanilla brewing table, one copy for every platform: which ingredient turns which base potion into which, and
 * which turns a bottle into a splash or lingering one. {@link #plan} walks it from a bottle to a target.
 */
public final class BrewRecipes {
  public static final Id WATER = Id.minecraft("water");
  public static final Id NETHER_WART = Id.minecraft("nether_wart");
  public static final Id GUNPOWDER = Id.minecraft("gunpowder");
  public static final Id DRAGON_BREATH = Id.minecraft("dragon_breath");
  public static final Id REDSTONE = Id.minecraft("redstone");
  public static final Id GLOWSTONE = Id.minecraft("glowstone_dust");
  public static final Id FERMENTED_SPIDER_EYE = Id.minecraft("fermented_spider_eye");
  public static final Id BLAZE_POWDER = Id.minecraft("blaze_powder");

  private static final String AWKWARD = "awkward";
  private static final List<Edge> EDGES = edges();
  private static final Map<State, List<Step>> NEXT = index();

  private BrewRecipes() {
  }

  /** What a bottle holds: its container and base potion path, such as {@code strong_healing}. */
  public record State(Form form, String potion) {
  }

  /** One brewing stand cycle: put {@code ingredient} in, get {@code result}. */
  public record Step(Id ingredient, State result) {
  }

  /** The three bottle kinds, in the order a brew moves through them. */
  public enum Form {
    POTION(Id.minecraft("potion")), SPLASH(Id.minecraft("splash_potion")), LINGERING(Id.minecraft("lingering_potion"));

    private final Id item;

    Form(Id item) {
      this.item = item;
    }

    public Id item() {
      return item;
    }

    public static @Nullable Form of(Id item) {
      for (Form form : values()) {
        if (form.item.equals(item)) {
          return form;
        }
      }
      return null;
    }
  }

  private record Edge(String from, Id ingredient, String to) {
  }

  /** The state of a plain vanilla potion item; null for anything else, including a potion with custom effects. */
  public static @Nullable State of(@Nullable ItemRef item) {
    if (item == null || item.isEmpty()) {
      return null;
    }
    Form form = Form.of(item.type());
    PotionContents contents = item.potionContents().orElse(null);
    if (form == null || contents == null || contents.potion() == null || !contents.customEffects().isEmpty()
        || !"minecraft".equals(contents.potion().namespace())) {
      return null;
    }
    return new State(form, contents.potion().path());
  }

  /** The steps from {@code from} to {@code target}, fewest first; empty when already there, null when no path exists. */
  public static @Nullable List<Step> plan(State from, State target) {
    if (from.equals(target)) {
      return List.of();
    }
    Map<State, Step> via = new HashMap<>();
    Map<State, State> before = new HashMap<>();
    Set<State> seen = new HashSet<>(Set.of(from));
    Deque<State> queue = new ArrayDeque<>(List.of(from));
    while (!queue.isEmpty()) {
      State at = queue.poll();
      for (Step step : NEXT.getOrDefault(at, List.of())) {
        if (!seen.add(step.result())) {
          continue;
        }
        via.put(step.result(), step);
        before.put(step.result(), at);
        if (step.result().equals(target)) {
          List<Step> path = new ArrayList<>();
          for (State walk = target; !walk.equals(from); walk = before.get(walk)) {
            path.add(via.get(walk));
          }
          Collections.reverse(path);
          return List.copyOf(path);
        }
        queue.add(step.result());
      }
    }
    return null;
  }

  /** What {@code ingredient} turns {@code from} into, or null when vanilla brews nothing from the pair. */
  public static @Nullable State brew(State from, Id ingredient) {
    for (Step step : NEXT.getOrDefault(from, List.of())) {
      if (step.ingredient().equals(ingredient)) {
        return step.result();
      }
    }
    return null;
  }

  /** Every base potion path the table can brew from water, water and awkward included. */
  public static Set<String> potions() {
    Set<String> potions = new LinkedHashSet<>();
    for (Edge edge : EDGES) {
      potions.add(edge.from());
      potions.add(edge.to());
    }
    return Collections.unmodifiableSet(potions);
  }

  private static Map<State, List<Step>> index() {
    Map<State, List<Step>> next = new HashMap<>();
    for (Edge edge : EDGES) {
      next.computeIfAbsent(new State(Form.POTION, edge.from()), (State ignored) -> new ArrayList<>())
          .add(new Step(edge.ingredient(), new State(Form.POTION, edge.to())));
    }
    Set<String> potions = potions();
    for (String potion : potions) {
      next.computeIfAbsent(new State(Form.POTION, potion), (State ignored) -> new ArrayList<>())
          .add(new Step(GUNPOWDER, new State(Form.SPLASH, potion)));
      next.computeIfAbsent(new State(Form.SPLASH, potion), (State ignored) -> new ArrayList<>())
          .add(new Step(DRAGON_BREATH, new State(Form.LINGERING, potion)));
    }
    return next;
  }

  private static List<Edge> edges() {
    List<Edge> edges = new ArrayList<>();
    edges.add(new Edge("water", NETHER_WART, AWKWARD));
    edges.add(new Edge("water", FERMENTED_SPIDER_EYE, "weakness"));
    edges.add(new Edge("water", GLOWSTONE, "thick"));
    edges.add(new Edge("water", REDSTONE, "mundane"));
    awkward(edges, "golden_carrot", "night_vision");
    awkward(edges, "magma_cream", "fire_resistance");
    awkward(edges, "rabbit_foot", "leaping");
    awkward(edges, "sugar", "swiftness");
    awkward(edges, "pufferfish", "water_breathing");
    awkward(edges, "glistering_melon_slice", "healing");
    awkward(edges, "spider_eye", "poison");
    awkward(edges, "ghast_tear", "regeneration");
    awkward(edges, "blaze_powder", "strength");
    awkward(edges, "turtle_helmet", "turtle_master");
    awkward(edges, "phantom_membrane", "slow_falling");
    awkward(edges, "stone", "infested");
    awkward(edges, "slime_block", "oozing");
    awkward(edges, "cobweb", "weaving");
    awkward(edges, "breeze_rod", "wind_charged");
    for (String lasting : List.of("night_vision", "invisibility", "fire_resistance", "leaping", "swiftness", "slowness",
        "water_breathing", "poison", "regeneration", "strength", "weakness", "slow_falling", "turtle_master")) {
      edges.add(new Edge(lasting, REDSTONE, "long_" + lasting));
    }
    for (String strong : List.of("leaping", "swiftness", "slowness", "healing", "harming", "poison", "regeneration", "strength",
        "turtle_master")) {
      edges.add(new Edge(strong, GLOWSTONE, "strong_" + strong));
    }
    corrupt(edges, "night_vision", "invisibility");
    corrupt(edges, "long_night_vision", "long_invisibility");
    corrupt(edges, "leaping", "slowness");
    corrupt(edges, "long_leaping", "long_slowness");
    corrupt(edges, "swiftness", "slowness");
    corrupt(edges, "long_swiftness", "long_slowness");
    corrupt(edges, "healing", "harming");
    corrupt(edges, "strong_healing", "strong_harming");
    corrupt(edges, "poison", "harming");
    corrupt(edges, "long_poison", "harming");
    corrupt(edges, "strong_poison", "strong_harming");
    return List.copyOf(edges);
  }

  private static void awkward(List<Edge> edges, String ingredient, String result) {
    edges.add(new Edge(AWKWARD, Id.minecraft(ingredient), result));
  }

  private static void corrupt(List<Edge> edges, String from, String to) {
    edges.add(new Edge(from, FERMENTED_SPIDER_EYE, to));
  }
}
