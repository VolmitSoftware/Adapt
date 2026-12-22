package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.viewer.GlowColor;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Pickaxe, second ability: while you mine, your nearest wolf growls when a creeper comes close, and the
 * creeper glows for you.
 */
public final class CaveWarning extends PairAbility<CaveWarning.Config> {
  private static final Id CREEPER = Id.minecraft("creeper");
  private static final Id WOLF = Id.minecraft("wolf");
  private static final GlowLayer LAYER = new GlowLayer(Id.adapt("glow/taming_cave_warning"), 650);
  private final Map<UUID, Long> minedAt = playerState();
  private final Map<UUID, Long> warnedAt = new ConcurrentHashMap<>();

  public CaveWarning(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("creeper_head"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    warnedAt.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (!e.isCancelled() && ItemKinds.isPickaxe(e.player().inventory().mainHand())) {
      minedAt.put(e.player().uuid(), System.currentTimeMillis());
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    minedAt.remove(e.player().uuid());
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (PlayerProfile data : learnedCandidates(now)) {
      PlayerRef player = data.player();
      Long mined = player == null ? null : minedAt.get(player.uuid());
      if (mined != null && now - mined <= getConfig().miningMillis) {
        AdaptApi.scheduler().runEntity(player, () -> watch(player));
      }
    }
  }

  private void watch(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    LivingRef creeper = nearestCreeper(player, byLevel(getConfig().radiusByLevel, level));
    if (creeper != null) {
      fire(player, creeper, creeper.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef creeper = use.target();
    LivingRef wolf = TamePets.nearest(player, getConfig().wolfRadius, (LivingRef pet) -> WOLF.equals(pet.type()));
    if (creeper == null || wolf == null) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    warnedAt.put(creeper.uuid(), now);
    if (warnedAt.size() > 256) {
      warnedAt.values().removeIf((Long at) -> now - at > getConfig().rewarnMillis);
    }
    GuardFx.cue(this, wolf, TamingDeclarations.CUE_GROWL, FxArgs.builder().entity("at", creeper.uuid()).build(),
        FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player, (FxEmitter emitter) -> emitter.sound(Sounds.ENTITY_WOLF_GROWL, 1F, 0.8F));
    ViewerGlowPort glow = ViewerGlowPort.current();
    if (glow != null && glow.isAvailable() && glow.set(LAYER, creeper, player, GlowColor.RED)) {
      AdaptApi.scheduler().runEntity(player, () -> glow.unset(LAYER, creeper.uuid(), creeper.entityId(), player),
          getConfig().glowTicks);
    }
    return Outcome.INSTANT;
  }

  private @Nullable LivingRef nearestCreeper(PlayerRef player, double radius) {
    long now = System.currentTimeMillis();
    LivingRef nearest = null;
    double nearestSquared = radius * radius;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (!(entity instanceof LivingRef creeper) || !CREEPER.equals(entity.type()) || creeper.isDead()) {
        continue;
      }
      Long warned = warnedAt.get(entity.uuid());
      double distanceSquared = entity.location().distanceSquared(player.location());
      if ((warned == null || now - warned >= getConfig().rewarnMillis) && distanceSquared <= nearestSquared) {
        nearestSquared = distanceSquared;
        nearest = creeper;
      }
    }
    return nearest;
  }

  @ConfigDescription("While you mine, your nearest wolf growls at creepers coming close and they glow for you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How close a creeper comes before the warning, at levels 1, 2 and 3, in blocks.", impact = "Higher values warn earlier.")
    double[] radiusByLevel = {12D, 18D, 24D};
    @ConfigDoc(value = "How long after breaking a block with a pickaxe you count as mining, in milliseconds.", impact = "Higher values keep the watch on longer.")
    long miningMillis = 10_000L;
    @ConfigDoc(value = "Farthest the warning wolf can be from you, in blocks.", impact = "Higher values let farther wolves warn you.")
    double wolfRadius = 16D;
    @ConfigDoc(value = "Time before the same creeper is warned about again, in milliseconds.", impact = "Lower values repeat the warning more often.")
    long rewarnMillis = 10_000L;
    @ConfigDoc(value = "Ticks the creeper glows for you.", impact = "Higher values keep it lit longer.")
    long glowTicks = 80L;
  }
}
