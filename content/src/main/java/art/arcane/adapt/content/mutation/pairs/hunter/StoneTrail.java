package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.GlowLayers;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.viewer.GlowColor;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Pickaxe, second ability: a wounded mob on your blood trail that hides behind rock glows for you
 * through it, so it can still be followed.
 */
public final class StoneTrail extends PairAbility<StoneTrail.Config> {
  private static final String OUTLINE = "stone-trail";
  private static final int OUTLINE_TICKS = 30;
  private final Map<UUID, EntityRef> shown = playerState();

  public StoneTrail(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone"));
    setInterval(1000);
    requires(StalkersTrail.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().throughBlocksByLevel, level), 1);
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
        AdaptApi.scheduler().runEntity(player, () -> follow(player));
      }
    }
  }

  private void follow(PlayerRef player) {
    int level = getActiveLevel(player);
    EntityRef prey = level <= 0 ? null : HunterKit.nearestTrailed(player);
    EntityRef before = shown.get(player.uuid());
    boolean show = prey != null && shows(player, prey, level);
    if (before != null && (!show || !before.uuid().equals(prey.uuid()))) {
      ViewerGlowPort.current().unset(GlowLayers.HUNTER, before, player);
      MarkPort.current().clearViewerKey(HunterFidelity.MARKS, OUTLINE, player.uuid());
      shown.remove(player.uuid());
    }
    if (show && (before == null || !before.uuid().equals(prey.uuid()))) {
      fire(player, null, null, false, prey);
    } else if (show) {
      HunterFidelity.outline(player, OUTLINE, prey, HunterFidelity.BLOOD, OUTLINE_TICKS);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityRef prey = context(EntityRef.class);
    if (prey == null || !HunterFidelity.outline(use.player(), OUTLINE, prey, HunterFidelity.BLOOD, OUTLINE_TICKS)
        && !ViewerGlowPort.current().set(GlowLayers.HUNTER, prey, use.player(), GlowColor.RED)) {
      return Outcome.MISSED;
    }
    shown.put(use.player().uuid(), prey);
    return Outcome.INSTANT;
  }

  /** Whether the prey is hidden from the player by at least one solid block and at most the level's depth of rock. */
  boolean shows(PlayerRef player, EntityRef prey, int level) {
    Loc eye = player.eyeLocation();
    Loc target = prey.location().add(0D, prey.height() * 0.5D, 0D);
    WorldRef world = player.world();
    if (!target.sameWorld(eye)) {
      return false;
    }
    Vec3 to = target.position().subtract(eye.position());
    double distance = to.length();
    if (distance < 1D || distance > getConfig().maxDistance) {
      return false;
    }
    Vec3 step = to.multiply(1D / distance);
    int solid = 0;
    int allowed = byLevel(getConfig().throughBlocksByLevel, level);
    for (double travelled = 0.5D; travelled < distance; travelled += 1D) {
      Vec3 at = eye.position().add(step.multiply(travelled));
      if (world.blockAt(at.toBlockPos()).isSolid() && ++solid > allowed) {
        return false;
      }
    }
    return solid > 0;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    shown.remove(e.player().uuid());
  }

  @ConfigDescription("A trailed mob hidden behind a few blocks of rock glows for you through it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most solid blocks the glow shows through at levels 1, 2 and 3.", impact = "Higher values follow prey deeper into rock.")
    int[] throughBlocksByLevel = {8, 16, 24};
    @ConfigDoc(value = "Farthest prey that can glow through rock, in blocks.", impact = "Higher values trace farther but read more blocks each second.")
    double maxDistance = 48D;
  }
}
