package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedMeditation;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Blocking, third ability: Meditation keeps working with a shield in the off hand, and builds faster
 * while the shield is raised.
 */
public final class GuardedStillness extends MeditationAbility<GuardedStillness.Config> {
  private final Map<UUID, Loc> seats = new ConcurrentHashMap<>();
  private final Map<UUID, Long> fights = new ConcurrentHashMap<>();

  public GuardedStillness(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("amethyst_shard"));
    needs(PlatformNeed.attribute(Attributes.MAX_ABSORPTION));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().extraCapByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().raisedBonusByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    long now = System.currentTimeMillis();
    if (e.damager() instanceof PlayerRef attacker) {
      fights.put(attacker.uuid(), now);
    }
    if (e.entity() instanceof PlayerRef victim) {
      fights.put(victim.uuid(), now);
    }
  }

  @Override
  protected boolean meditates(PlayerRef player) {
    Loc at = player.location();
    Loc seat = seats.put(player.uuid(), at);
    Long fought = fights.get(player.uuid());
    return player.isSneaking() && !ItemKinds.isItem(player.inventory().mainHand())
        && BlockingShields.isShield(player.inventory().offHand()) && UnarmedKit.meditation(player) != null
        && UnarmedMeditation.isStill(seat, at, getConfig().stillSquared)
        && (fought == null || System.currentTimeMillis() - fought >= getConfig().calmMillis);
  }

  @Override
  protected boolean pulse(PlayerRef player, int level) {
    double cap = UnarmedKit.meditationCap(player) + byLevel(getConfig().extraCapByLevel, level);
    AdaptAttributeService.get().apply(player, getId().toString(), "cap", Attributes.MAX_ABSORPTION, cap,
        AttributeOperation.ADD_VALUE);
    double gain = getConfig().meditationGain * (1D + (player.isBlocking() ? byLevel(getConfig().raisedBonusByLevel, level) : 0D));
    if (UnarmedKit.absorb(player, gain, cap) <= 0D) {
      return false;
    }
    FxArgs args = FxArgs.builder().number("yaw", player.location().yaw()).number("points", player.isBlocking() ? 12 : 6).build();
    cue(player.location().add(0D, 1.1D, 0D), new FxCue(UnarmedDeclarations.cue("guarded_still"), args), FxPriority.AMBIENT,
        FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.END_ROD, 2, 0.2D, 0.3D, 0.2D, 0.01D, 0D));
    return true;
  }

  @Override
  protected void idle(PlayerRef player) {
    if (player.absorption() <= 0D) {
      AdaptAttributeService.get().remove(player, getId().toString(), "cap", Attributes.MAX_ABSORPTION);
    }
  }

  @ConfigDescription("Meditation works with a shield in the off hand and builds faster while it is raised.")
  public static class Config extends MeditationAbility.Config {
    @ConfigDoc(value = "Absorption cap added on top of Meditation's at levels 1, 2 and 3.", impact = "Higher values store more absorption.")
    double[] extraCapByLevel = {2D, 4D, 6D};
    @ConfigDoc(value = "Extra build speed while the shield is raised at levels 1, 2 and 3.", impact = "Higher values build faster behind the shield.")
    double[] raisedBonusByLevel = {0.25D, 0.5D, 0.75D};
    @ConfigDoc(value = "Absorption gained each second, as Meditation builds it.", impact = "Match it to Meditation's gain per pulse.")
    double meditationGain = 0.5D;
    @ConfigDoc(value = "Time after a fight before the shield meditation starts, in milliseconds.", impact = "Match it to Meditation's combat lockout.")
    long calmMillis = 8000L;
    @ConfigDoc(value = "Squared distance you may drift and still count as still.", impact = "Higher values tolerate more drift.")
    double stillSquared = 0.01D;
  }
}
