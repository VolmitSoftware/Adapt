package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsHeavyFrame;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/** Kinetics leading Golemancy, second ability: with a golem beside you, sneaking with a mace or spear makes you immovable. */
public final class GolemAnchor extends PairAbility<GolemAnchor.Config> {
  private static final String SLOT = "golem-anchor";
  private static final int CHECK_TICKS = 10;
  private final Map<UUID, Boolean> anchored = playerState();

  public GolemAnchor(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_trapdoor"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().golemRangeByLevel, level), 0), 1);
    statLore(v, Format.pc(getConfig().resistance, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    refresh(e.player(), e.isSneaking());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (p.isSneaking() && p.ticksLived() % CHECK_TICKS == 0) {
      refresh(p, true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    anchored.remove(e.player().uuid());
  }

  void refresh(PlayerRef p, boolean sneaking) {
    int level = getActiveLevel(p);
    boolean wanted = sneaking && level > 0 && KineticsKit.holdsMaceOrSpear(p)
        && KineticsKit.learned(KineticsHeavyFrame.ID, p) > 0
        && !LanceRally.golems(p, byLevel(getConfig().golemRangeByLevel, level), 1).isEmpty();
    if (wanted && !anchored.containsKey(p.uuid())) {
      fire(p, null, p.location(), false);
    } else if (!wanted && anchored.remove(p.uuid()) != null) {
      AdaptAttributeService.get().remove(p, getId().toString(), SLOT, Attributes.KNOCKBACK_RESISTANCE);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    if (!p.hasAttribute(Attributes.KNOCKBACK_RESISTANCE)) {
      return Outcome.MISSED;
    }
    anchored.put(p.uuid(), Boolean.TRUE);
    AdaptAttributeService.get().apply(p, getId().toString(), SLOT, Attributes.KNOCKBACK_RESISTANCE,
        getConfig().resistance, AttributeOperation.ADD_VALUE);
    fx(p.location(), FxPriority.TRANSITION, FxKind.AESTHETIC, p).ring(Particles.CLOUD, 0.6D, 8, 0.05D);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Heavy Frame draws on your golems: with one beside you, sneaking with a mace or spear makes you immovable.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach to the golem at levels 1, 2 and 3, in blocks.", impact = "Higher values let the golem stand farther off.")
    double[] golemRangeByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Knockback resistance added while anchored.", impact = "1 makes you immovable.")
    double resistance = 1D;
  }
}
