package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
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

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** TragOul leading Excavation, third ability: standing on soul sand or soul soil, Soul Siphon heals you more. */
public final class SoulSoilSiphon extends PairAbility<SoulSoilSiphon.Config> {
  private static final Set<Id> SOUL_GROUND = Set.of(Id.minecraft("soul_sand"), Id.minecraft("soul_soil"));

  private final OverflowHealWindow window = new OverflowHealWindow();
  private final Map<UUID, Budget> budgets = new ConcurrentHashMap<>();

  public SoulSoilSiphon(MutationSlot slot) {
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
        || !onSoulGround(dealer)) {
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
    TragoulCues.play(this, player.location(), TragOulDeclarations.CUE_SOUL_SOIL, FxArgs.EMPTY, FxPriority.TRANSITION,
        player, (FxEmitter fx) -> {
          ElementLooks.flamesRig(this, player.location(), 0.6D, 0.35D, true, 10, FxKind.AESTHETIC, player);
          fx.sound(Sounds.BLOCK_SOUL_SAND_STEP, 0.6F, 0.8F);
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

  private static boolean onSoulGround(PlayerRef player) {
    BlockRef feet = player.world().blockAt(player.location());
    return SOUL_GROUND.contains(feet.type()) || SOUL_GROUND.contains(feet.relative(BlockFace.DOWN).type());
  }

  private record Siphoned(double health) {
  }

  private record Budget(long start, double healed) {
  }

  @ConfigDescription("Soul Siphon heals you more while you stand on soul sand or soul soil.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra share of Soul Siphon's healing at levels 1, 2 and 3.", impact = "Higher values heal more on soul ground.")
    double[] bonusByLevel = {0.1D, 0.2D, 0.3D};
    @ConfigDoc(value = "Ticks after a heal in which further healing plays no new cue.", impact = "Higher values keep a long fight quieter.")
    int quietTicks = 60;
  }
}
