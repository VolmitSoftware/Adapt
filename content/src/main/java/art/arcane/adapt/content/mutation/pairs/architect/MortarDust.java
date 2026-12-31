package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectDemolition;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Stealth, second ability: erasing one of your blocks with Mason's Eraser leaves a puff of mortar
 * dust. Mobs inside it that were after you lose you and cannot take you back as a target until it settles, as if a
 * Smoke Pellet had hit them.
 */
public final class MortarDust extends PairAbility<MortarDust.Config> {
  private static final Rgb MORTAR = Rgb.of(0xD8D0C0);
  private final PlacedBlocks placed = new PlacedBlocks(256);
  private final Map<UUID, Blinded> blinded = new ConcurrentHashMap<>();

  public MortarDust(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gravel"));
    requires(ArchitectDemolition.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().lostMillisByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 1), 2);
  }

  @Override
  public void unregister() {
    blinded.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (!e.isCancelled() && getActiveLevel(e.player()) > 0) {
      placed.record(e.player(), e.block());
    }
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || placed.isEmpty() || getActiveLevel(player) <= 0
        || !placed.placedBy(e.block(), player.uuid(), getConfig().windowMillis)) {
      return;
    }
    placed.forget(e.block());
    ArchitectDemolition eraser = owned(ArchitectDemolition.ID, ArchitectDemolition.class);
    if (eraser != null && Parents.level(eraser, player) > 0) {
      fire(player, null, e.block().center(), false, e.block());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (blinded.isEmpty() || !(e.target() instanceof PlayerRef player)) {
      return;
    }
    Blinded dust = blinded.get(e.entity().uuid());
    if (dust == null) {
      return;
    }
    if (System.currentTimeMillis() > dust.untilMillis()) {
      blinded.remove(e.entity().uuid(), dust);
    } else if (dust.player().equals(player.uuid())) {
      e.setCancelled(true);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    placed.forget(e.player().uuid());
    blinded.values().removeIf((Blinded dust) -> dust.player().equals(e.player().uuid()));
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef block = context(BlockRef.class);
    PlayerRef player = use.player();
    if (block == null) {
      return Outcome.MISSED;
    }
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    Loc center = block.center();
    List<EntityRef> near = block.world().entitiesIn(Box.around(center.position(), radius, radius, radius),
        (EntityRef entity) -> entity instanceof MobRef mob && mob.target() != null
            && player.uuid().equals(mob.target().uuid()));
    long now = System.currentTimeMillis();
    long until = now + byLevel(getConfig().lostMillisByLevel, use.level());
    int lost = 0;
    for (EntityRef entity : near) {
      if (lost >= getConfig().mostMobs || entity.location().distanceSquared(center) > radius * radius) {
        continue;
      }
      LoseTarget.drop((MobRef) entity);
      blinded.put(entity.uuid(), new Blinded(player.uuid(), until));
      lost++;
    }
    if (lost == 0) {
      return Outcome.MISSED;
    }
    blinded.values().removeIf((Blinded dust) -> dust.untilMillis() < now);
    int ticks = (int) Math.max(1L, (until - now) / 50L);
    StealthFx.openSmoke(this, center, FieldSpec.builder(AdaptIds.EntityStyles.SMOKE, radius)
        .shape(FieldSpec.Shape.SPHERE, radius).lifetimeTicks(ticks).owner(player).blocksSight(), radius, ticks,
        StealthFx.smokeTint(MORTAR), player);
    cue(center, new FxCue(ArchitectDeclarations.Cues.MORTAR_PUFF, FxArgs.builder().number("radius", radius).build()), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player, (FxEmitter fallback) -> fallback
        .particle(Particles.SMOKE, 3, 0D, 0D, 0D, radius * 0.23D, 0.008D)
        .particle(Particles.WHITE_ASH, 2, 0D, 0D, 0D, radius * 0.2D, 0.004D)
        .sound(Sounds.BLOCK_GRAVEL_BREAK, 0.28F, 0.74F));
    return Outcome.INSTANT;
  }

  /** A mob that lost {@code player} in the dust until {@code untilMillis}. */
  private record Blinded(UUID player, long untilMillis) {
  }

  @ConfigDescription("Erasing one of your blocks with Mason's Eraser leaves dust that makes the mobs after you lose you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a mob in the dust cannot target you again at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give you longer to slip away.")
    long[] lostMillisByLevel = {2_000L, 3_000L, 4_000L};
    @ConfigDoc(value = "Blocks around the erased block the dust reaches at levels 1, 2 and 3.", impact = "Higher values catch mobs farther from the block.")
    double[] radiusByLevel = {2.5D, 3.5D, 4.5D};
    @ConfigDoc(value = "Most mobs one puff of dust can catch.", impact = "Higher values lose bigger crowds.")
    int mostMobs = 8;
    @ConfigDoc(value = "How long a placement counts as yours to erase, in milliseconds; keep it near Mason's Eraser's window.", impact = "Higher values let older blocks puff dust.")
    long windowMillis = 60_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
