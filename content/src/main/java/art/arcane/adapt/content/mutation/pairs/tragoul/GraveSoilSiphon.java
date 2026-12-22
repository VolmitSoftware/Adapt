package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSoulSiphon;
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** TragOul leading Excavation, third ability: standing on soft ground a shovel digs, Soul Siphon heals you more. */
public final class GraveSoilSiphon extends PairAbility<GraveSoilSiphon.Config> {
  private static final Set<String> SOUL_GROUND = Set.of("soul_sand", "soul_soil");
  private static final Map<String, String> STEPS = Map.ofEntries(
      Map.entry("grass_block", "block.grass.step"), Map.entry("mycelium", "block.grass.step"),
      Map.entry("dirt_path", "block.grass.step"), Map.entry("rooted_dirt", "block.rooted_dirt.step"),
      Map.entry("sand", "block.sand.step"), Map.entry("red_sand", "block.sand.step"),
      Map.entry("mud", "block.mud.step"), Map.entry("muddy_mangrove_roots", "block.muddy_mangrove_roots.step"),
      Map.entry("soul_sand", "block.soul_sand.step"), Map.entry("soul_soil", "block.soul_soil.step"),
      Map.entry("snow", "block.snow.step"), Map.entry("snow_block", "block.snow.step"));

  private final OverflowHealWindow window = new OverflowHealWindow();
  private final Map<UUID, Budget> budgets = new ConcurrentHashMap<>();

  public GraveSoilSiphon(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_soil"));
    requires(TragoulSoulSiphon.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef dealer = OverflowHeal.dealer(e);
    if (dealer == null || !(e.entity() instanceof LivingRef victim) || getActiveLevel(dealer) <= 0
        || !onSoftGround(dealer)) {
      return;
    }
    double siphoned = OverflowHeal.siphonHeal(dealer, e, victim);
    if (siphoned <= 0D) {
      return;
    }
    boolean farmed = Mutations.farmed(dealer, victim);
    if (window.open(dealer.uuid())) {
      if (!farmed) {
        heal(dealer, getActiveLevel(dealer), siphoned);
      }
      return;
    }
    fire(dealer, victim, victim.location(), farmed, new Siphoned(siphoned));
  }

  @Override
  public Outcome run(BlockUse use) {
    Siphoned siphoned = context(Siphoned.class);
    PlayerRef player = use.player();
    if (siphoned == null || !heal(player, use.level(), siphoned.health())) {
      return Outcome.MISSED;
    }
    window.start(player.uuid(), getConfig().quietTicks);
    BlockRef ground = softGround(player);
    Id type = ground == null ? Id.minecraft("dirt") : ground.type();
    FxArgs args = FxArgs.builder().id("ground", type).build();
    TragoulCues.play(this, player.location(), TragOulDeclarations.CUE_SOUL_SOIL, args, FxPriority.TRANSITION,
        player, (FxEmitter fx) -> {
          if (SOUL_GROUND.contains(type.path())) {
            ElementLooks.flamesRig(this, player.location(), 0.6D, 0.35D, true, 10, FxKind.AESTHETIC, player);
          } else if (ground != null) {
            fx.ring(Particles.blockCrack(ground.state()), 0.6D, 6, 0.1D);
          }
          fx.sound(stepSound(type), 0.6F, 0.8F);
        });

    return Outcome.lasting(player, getConfig().quietTicks);
  }

  @Override
  public void unregister() {
    window.clear();
    budgets.clear();
    super.unregister();
  }

  /** Heals the bonus share of what Soul Siphon gave, within the bonus share of its cap each second. */
  private boolean heal(PlayerRef player, int level, double siphoned) {
    double bonus = byLevel(getConfig().bonusByLevel, level);
    long now = System.currentTimeMillis();
    Budget budget = budgets.compute(player.uuid(),
        (UUID ignored, Budget held) -> held == null || now - held.start() >= 1000L ? new Budget(now, 0D) : held);
    double room = (OverflowHeal.siphonCap(player) * bonus) - budget.healed();
    double missing = player.maxHealth() - player.health();
    double heal = Math.min(Math.min(siphoned * bonus, room), missing);
    if (heal <= 0D) {
      return false;
    }
    budgets.put(player.uuid(), new Budget(budget.start(), budget.healed() + heal));
    player.setHealth(player.health() + heal);
    return true;
  }

  private static boolean onSoftGround(PlayerRef player) {
    return softGround(player) != null;
  }

  /** The soft ground block at or under the player's feet, or null. */
  static @Nullable BlockRef softGround(PlayerRef player) {
    BlockRef feet = player.world().blockAt(player.location());
    if (ExcavationSoftFall.isSoftGround(feet.type())) {
      return feet;
    }
    BlockRef below = feet.relative(BlockFace.DOWN);
    return ExcavationSoftFall.isSoftGround(below.type()) ? below : null;
  }

  /** The step sound of a soft ground block, the gravel step for one without its own. */
  static Id stepSound(Id ground) {
    return Id.minecraft(STEPS.getOrDefault(ground.path(), "block.gravel.step"));
  }

  private record Siphoned(double health) {
  }

  private record Budget(long start, double healed) {
  }

  @ConfigDescription("Soul Siphon heals you more while you stand on soft diggable ground.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra share of Soul Siphon's healing at levels 1, 2 and 3.", impact = "Higher values heal more on soft ground.")
    double[] bonusByLevel = {0.25D, 0.5D, 0.75D};
    @ConfigDoc(value = "Ticks after a heal in which further healing plays no new cue.", impact = "Higher values keep a long fight quieter.")
    int quietTicks = 60;
  }
}
