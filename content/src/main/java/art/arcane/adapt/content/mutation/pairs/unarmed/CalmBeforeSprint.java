package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Agility, third ability: leaving a Meditation that built enough absorption starts your next sprint
 * with Wind Up's speed already built.
 */
public final class CalmBeforeSprint extends MeditationAbility<CalmBeforeSprint.Config> {
  static final Id CHI_COIL = LayerLook.declare(Id.adapt("unarmed/chi_coil"), LayerLook.aura(0x7FFFD4));
  private final Map<UUID, Double> sessions = new ConcurrentHashMap<>();
  private final Map<UUID, Long> primed = new ConcurrentHashMap<>();

  public CalmBeforeSprint(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
    needs(PlatformNeed.attribute(Attributes.MOVEMENT_SPEED));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().windUpByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().absorptionNeededByLevel, level), 0), 2);
  }

  @Override
  protected boolean pulse(PlayerRef player, int level) {
    sessions.putIfAbsent(player.uuid(), player.absorption());
    return false;
  }

  @Override
  protected void idle(PlayerRef player) {
    Double start = sessions.remove(player.uuid());
    int level = getActiveLevel(player);
    if (start != null && level > 0 && player.absorption() - start >= byLevel(getConfig().absorptionNeededByLevel, level)) {
      primed.put(player.uuid(), System.currentTimeMillis() + getConfig().primedMillis);
      UnarmedFx.layer(player, CHI_COIL, 1, null, (int) (getConfig().primedMillis / 50L), null);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSprintEvent e) {
    PlayerRef player = e.player();
    if (!e.isSprinting()) {
      return;
    }
    Long until = primed.remove(player.uuid());
    if (until != null && System.currentTimeMillis() <= until) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    if (context(PlayerToggleSprintEvent.class) == null) {
      return super.run(use);
    }
    PlayerRef player = use.player();
    double bonus = getConfig().windUpTop * byLevel(getConfig().windUpByLevel, use.level());
    AdaptAttributeService.get().applyTimed(player, getId().toString(), "wind-up", Attributes.MOVEMENT_SPEED, bonus,
        AttributeOperation.ADD_MULTIPLIED_BASE, getConfig().sprintTicks);
    LayerPort.current().hide(player, CHI_COIL);
    return Outcome.lasting(player, getConfig().sprintTicks);
  }

  @ConfigDescription("Leaving Meditation starts your next sprint with Wind Up's speed already built.")
  public static class Config extends MeditationAbility.Config {
    @ConfigDoc(value = "Share of Wind Up's top speed you start with at levels 1, 2 and 3.", impact = "Higher values start faster.")
    double[] windUpByLevel = {0.4D, 0.7D, 1D};
    @ConfigDoc(value = "Absorption the Meditation must have built at levels 1, 2 and 3.", impact = "Lower values prime the sprint sooner.")
    double[] absorptionNeededByLevel = {3D, 2D, 1D};
    @ConfigDoc(value = "Wind Up's top speed bonus, as a share of your walking speed.", impact = "Match it to Wind Up's top bonus.")
    double windUpTop = 0.3D;
    @ConfigDoc(value = "Ticks the built speed lasts once you sprint.", impact = "Higher values keep the burst longer.")
    int sprintTicks = 60;
    @ConfigDoc(value = "Time after Meditation the sprint stays primed, in milliseconds.", impact = "Higher values give longer to start running.")
    long primedMillis = 5000L;
  }
}
