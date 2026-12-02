package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairAbsorption;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Blocking leading Axes, third ability: hits taken in Bastion Stance with an axe in hand harden into Bark Hide
 * stacks, paid out as absorption when you step out of the stance.
 */
public final class HeartwoodStance extends PairAbility<HeartwoodStance.Config> {
  private static final double ABSORPTION_PER_STACK = 4D;
  private final Map<UUID, Integer> hits = playerState();
  private final Map<UUID, Integer> stacks = playerState();

  public HeartwoodStance(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().hitsPerStackByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().maxStacksByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef p) || !ShieldAbility.Guard.inStance(p) || !ItemKinds.isAxe(p.inventory().mainHand())) {
      return;
    }
    int level = getActiveLevel(p);
    if (level <= 0 || !usable()) {
      return;
    }
    int taken = hits.merge(p.uuid(), 1, Integer::sum);
    if (taken >= byLevel(getConfig().hitsPerStackByLevel, level)) {
      hits.remove(p.uuid());
      int now = stacks.merge(p.uuid(), 1, (Integer held, Integer one) -> Math.min(byLevel(getConfig().maxStacksByLevel, level), held + one));
      GuardFx.layer(p, LayerSpec.of(BlockingDeclarations.LAYER_BARK).value(now));
    }
  }

  @Handle
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef p = e.player();
    if (!e.isSneaking() && stacks.containsKey(p.uuid())) {
      fire(p, null, p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    hits.remove(p.uuid());
    Integer held = stacks.remove(p.uuid());
    GuardFx.hide(p, BlockingDeclarations.LAYER_BARK);
    if (held == null || held <= 0) {
      return Outcome.MISSED;
    }
    PairAbsorption.set(this, p, Math.max(p.absorption(), held * ABSORPTION_PER_STACK));
    cue(p.location().add(0, 1D, 0), new FxCue(BlockingDeclarations.CUE_BARK_SHED, FxArgs.builder().vector("direction", p.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
        .particle(Particles.COMPOSTER, 10, 0, 0.4D, 0.6D, 0.4D, 0.02D)
        .sound(Sounds.BLOCK_WOOD_PLACE, 0.8F, 0.7F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Hits taken in Bastion Stance with an axe in hand become absorption when you step out.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hits taken in the stance per Bark Hide stack at levels 1, 2 and 3.", impact = "Lower values harden faster.")
    int[] hitsPerStackByLevel = {3, 2, 2};
    @ConfigDoc(value = "Most Bark Hide stacks held this way at levels 1, 2 and 3; each is two hearts of absorption.", impact = "Higher values pay back more.")
    int[] maxStacksByLevel = {2, 3, 4};
  }
}
