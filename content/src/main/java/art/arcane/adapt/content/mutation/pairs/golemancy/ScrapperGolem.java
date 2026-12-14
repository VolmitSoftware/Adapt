package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * Golemancy leading Crafting, second ability: a Gatherer golem with shears in its home chest takes apart the damaged
 * tools and armor it picks up, as Deconstruction does, and delivers the materials home.
 */
public final class ScrapperGolem extends PairAbility<ScrapperGolem.Config> {
  private static final Id SHEARS = Id.minecraft("shears");
  private static final Map<String, Id> MATERIALS = Map.of("iron", Id.minecraft("iron_ingot"), "golden", Id.minecraft("gold_ingot"),
      "diamond", Id.minecraft("diamond"), "copper", Id.minecraft("copper_ingot"), "chainmail", Id.minecraft("iron_nugget"),
      "netherite", Id.minecraft("netherite_scrap"));
  private static final Map<String, Integer> PIECES = Map.of("sword", 2, "pickaxe", 3, "axe", 3, "shovel", 1, "hoe", 2,
      "helmet", 5, "chestplate", 8, "leggings", 7, "boots", 4);
  private static final int SCRAP_TICKS = 10;
  private final Golems.Cooldowns golems = new Golems.Cooldowns();

  public ScrapperGolem(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shears"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().itemsPerMinuteByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().returnByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void unregister() {
    golems.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(GolemTaskDoneEvent e) {
    if (GolemWork.PICKUP.equals(e.task().type()) && Golems.runs(e.golem(), GolemCoreType.GATHERER) && getActiveLevel(e.owner()) > 0
        && golems.ready(e.golem().id(), System.currentTimeMillis())) {
      fire(e.owner(), null, e.at(), false, e.golem());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    if (golem == null || GolemWork.chestTool(golem, (ItemRef item) -> SHEARS.equals(item.type())) == null) {
      return Outcome.MISSED;
    }
    for (String encoded : List.copyOf(golem.state().carried())) {
      ItemRef item = decode(encoded);
      ItemRef salvage = item == null ? null : salvage(item, byLevel(getConfig().returnByLevel, use.level()));
      if (salvage != null && golem.removeCarried(encoded)) {
        golems.start(golem.id(), System.currentTimeMillis(), (long) (60_000D / Math.max(1, byLevel(getConfig().itemsPerMinuteByLevel, use.level()))));
        scrap(use.player(), golem, item, salvage);
        return Outcome.INSTANT;
      }
    }
    return Outcome.MISSED;
  }

  /** The gear comes apart in the golem's hands before the parts go home, where clients draw golem layers. */
  private void scrap(PlayerRef owner, GolemHandle golem, ItemRef gear, ItemRef parts) {
    MobRef body = golem.entity();
    if (!GolemHands.hold(body, gear, SCRAP_TICKS)) {
      GolemWork.deliver(golem, List.of(parts));
      return;
    }
    cue(body.location().add(0, body.height() * 0.6D, 0), FxCue.of(GolemancyDeclarations.CUE_SCRAP), FxPriority.AMBIENT, FxKind.AESTHETIC,
        owner, (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 4, 0.2D).sound(Sounds.ENTITY_ITEM_BREAK, 0.6F, 0.8F));
    AdaptApi.scheduler().runEntity(body, () -> GolemWork.deliver(golem, List.of(parts)), SCRAP_TICKS,
        () -> GolemWork.deliver(golem, List.of(parts)));
  }

  /** The materials a damaged tool or armor piece comes apart into, or null for anything else. */
  static @Nullable ItemRef salvage(ItemRef item, double share) {
    int max = item.maxDamage();
    String path = item.type().path();
    int split = path.indexOf('_');
    if (max <= 0 || item.damage() <= 0 || split < 0) {
      return null;
    }
    Id material = MATERIALS.get(path.substring(0, split));
    Integer pieces = PIECES.get(path.substring(split + 1));
    if (material == null || pieces == null) {
      return null;
    }
    double left = 1D - (item.damage() / (double) max);
    int amount = (int) Math.floor(pieces * left * share);
    return amount <= 0 ? null : AdaptApi.platform().host().items().create(material, amount);
  }

  private static @Nullable ItemRef decode(String encoded) {
    try {
      return GolemState.decodeItem(encoded);
    } catch (RuntimeException unreadable) {
      return null;
    }
  }

  @ConfigDescription("Gatherer golems with shears at home take apart damaged tools and armor they pick up.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most items one golem takes apart a minute at levels 1, 2 and 3.", impact = "Higher values salvage faster.")
    int[] itemsPerMinuteByLevel = {1, 2, 3};
    @ConfigDoc(value = "Share of the materials left in the item that comes back at levels 1, 2 and 3.", impact = "Higher values return more.")
    double[] returnByLevel = {0.5D, 0.5D, 0.75D};
  }
}
