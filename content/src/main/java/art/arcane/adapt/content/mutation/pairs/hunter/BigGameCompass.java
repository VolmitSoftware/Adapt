package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/** Hunter leading Discovery, first ability: Omniscience, which stands in for Sixth Sense, reads out the nearest wild ravager, warden or elder guardian. */
public final class BigGameCompass extends PairAbility<BigGameCompass.Config> {
  private static final int QUARRY_MARK_TICKS = 100;
  private static final int STRIP_TICKS = 50;
  private final Map<UUID, UUID> quarries = playerState();

  public BigGameCompass(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("recovery_compass"));
    setInterval(2000);
    requires(Omniscience.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> sense(player));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    quarries.remove(e.player().uuid());
  }

  private void sense(PlayerRef player) {
    int level = getActiveLevel(player);
    LivingRef quarry = level <= 0 || HunterKit.level(player, Omniscience.ID) <= 0 ? null
        : nearest(player, byLevel(getConfig().reachByLevel, level));
    if (quarry == null) {
      quarries.remove(player.uuid());
      return;
    }
    if (quarry.uuid().equals(quarries.get(player.uuid()))) {
      show(player, quarry);
      return;
    }
    fire(player, quarry, null, false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef quarry = use.target();
    if (quarry == null) {
      return Outcome.MISSED;
    }
    quarries.put(use.player().uuid(), quarry.uuid());
    show(use.player(), quarry);
    HunterFidelity.outline(use.player(), "big-game", quarry, HunterFidelity.FOCUS, QUARRY_MARK_TICKS);
    return Outcome.INSTANT;
  }

  /** A marker on the compass strip where the client draws one, else the text readout. */
  private void show(PlayerRef player, LivingRef quarry) {
    MarkPort marks = MarkPort.current();
    if (!marks.renders(player) || !marks.pointer(HunterFidelity.MARKS, "big-game", player, quarry.location(),
        MarkPort.Pointer.COMPASS_STRIP, MarkStyle.outline(HunterFidelity.FOCUS), STRIP_TICKS)) {
      HunterKit.readout(this, player, quarry);
    }
  }

  private @Nullable LivingRef nearest(PlayerRef player, double reach) {
    Loc at = player.location();
    LivingRef best = null;
    double bestSquared = reach * reach;
    for (EntityRef entity : player.nearbyEntities(reach, Math.min(reach, getConfig().verticalReach), reach)) {
      if (!(entity instanceof LivingRef living) || living.isDead() || living.tameOwner() != null || !quarry(living.type())) {
        continue;
      }
      double squared = living.location().distanceSquared(at);
      if (squared <= bestSquared) {
        bestSquared = squared;
        best = living;
      }
    }
    return best;
  }

  private boolean quarry(Id type) {
    for (String kind : getConfig().quarries) {
      if (type.toString().equals(kind)) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Omniscience, which stands in for Sixth Sense, reads out the nearest wild ravager, warden or elder guardian with its distance.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the quarry is sensed at levels 1, 2 and 3, in blocks.", impact = "Higher values find big game farther away.")
    double[] reachByLevel = {64D, 96D, 128D};
    @ConfigDoc(value = "How far above and below you the search reaches, in blocks.", impact = "Higher values find quarry deeper underground but search more space.")
    double verticalReach = 48D;
    @ConfigDoc(value = "Entity ids counted as quarry.", impact = "Adding ids lets the compass point to more kinds of mob.")
    String[] quarries = {"minecraft:ravager", "minecraft:warden", "minecraft:elder_guardian"};
  }
}
