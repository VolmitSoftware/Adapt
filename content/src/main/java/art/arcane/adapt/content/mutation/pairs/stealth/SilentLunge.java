package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthVeil;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Vec3;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Swords, third ability: a Lunge Strike started out of a sneak reaches a little farther and carries
 * Silent Step's cover through the lunge as a short veil.
 */
public final class SilentLunge extends PairAbility<SilentLunge.Config> {
  private final Map<UUID, Long> rose = new ConcurrentHashMap<>();

  public SilentLunge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_sword"));
    needs(PlatformNeed.partialAttribute(Attributes.ENTITY_INTERACTION_RANGE, "the lunge reaches no farther"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().extraReachByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (!e.isSneaking() && getActiveLevel(e.player()) > 0) {
      rose.put(e.player().uuid(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || !combat.attacker().isSprinting()) {
      return;
    }
    Long at = rose.remove(combat.attacker().uuid());
    if (at != null && System.currentTimeMillis() - at <= getConfig().fromSneakMillis) {
      fire(combat.attacker(), combat.target(), combat.target().location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    rose.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double extra = byLevel(getConfig().extraReachByLevel, use.level());
    SwordsLungeStrike.surge(player, extra * getConfig().surgePerBlock, 0D);
    AdaptAttributeService.get().applyTimed(player, getId().toString(), "reach", Attributes.ENTITY_INTERACTION_RANGE,
        extra, AttributeOperation.ADD_VALUE, getConfig().coverTicks);
    StealthVeil.veil(player);
    Vec3 behind = player.location().direction().multiply(-1D);
    cue(player.location().add(0, 1, 0), new FxCue(StealthDeclarations.cue("lunge_smear"), FxArgs.builder()
            .number("dx", behind.x()).number("dz", behind.z()).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.SMOKE, 6, 0.3D));
    return Outcome.lasting(player, getConfig().coverTicks);
  }

  @Override
  public void unregister() {
    rose.clear();
    super.unregister();
  }

  @ConfigDescription("A Lunge Strike out of a sneak reaches farther and keeps you veiled through the lunge.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks of reach added to the lunge at levels 1, 2 and 3.", impact = "Higher values lunge farther.")
    double[] extraReachByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Forward push per block of extra reach.", impact = "Higher values carry you farther into the strike.")
    double surgePerBlock = 0.25D;
    @ConfigDoc(value = "How soon after leaving a sneak the lunge must start, in milliseconds.", impact = "Higher values forgive a slower sprint start.")
    long fromSneakMillis = 1_500L;
    @ConfigDoc(value = "How long the reach and veil last, in ticks.", impact = "Higher values keep the cover longer after the lunge.")
    int coverTicks = 20;
  }
}
