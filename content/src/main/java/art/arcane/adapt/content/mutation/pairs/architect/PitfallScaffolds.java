package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/**
 * Architect leading Hunter, first ability: scaffolds you sneak-place give way under hostile mobs. The mob drops through
 * and is held as if caught in a Hunter's Snare, and the scaffold comes back to you.
 */
public final class PitfallScaffolds extends PairAbility<PitfallScaffolds.Config> {
  private static final Id ROPE = LayerLook.declare(Id.adapt("architect/pitfall_rope"), LayerLook.tint(Id.minecraft("cobweb"), 0xE0FFFFFF));
  private static final Id SCAFFOLDING = Id.minecraft("scaffolding");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final PlacedBlocks armed = new PlacedBlocks(5);

  public PitfallScaffolds(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_trapdoor"));
    setInterval(500);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdMillisByLevel, level), 1), 1);
    statLore(v, byLevel(getConfig().armedByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level > 0 && (!BindingRoute.vanilla(player, ArchitectDeclarations.BIND_SCAFFOLD) ? BindingRoute.down(player, ArchitectDeclarations.BIND_SCAFFOLD) : player.isSneaking()) && SCAFFOLDING.equals(e.block().type())) {
      List<BlockRef> mine = armed.recent(player.uuid(), Long.MAX_VALUE);
      if (mine.size() >= byLevel(getConfig().armedByLevel, level)) {
        armed.forget(mine.getLast());
      }
      armed.record(player, e.block());
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    armed.forget(e.player().uuid());
  }

  @Override
  public void onTick() {
    if (armed.isEmpty()) {
      return;
    }
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player == null) {
        continue;
      }
      for (BlockRef scaffold : armed.recent(player.uuid(), Long.MAX_VALUE)) {
        AdaptApi.scheduler().runAt(scaffold.location(), () -> watch(player, scaffold));
      }
    }
  }

  private void watch(PlayerRef owner, BlockRef scaffold) {
    Box top = Box.around(scaffold.center().position().add(0D, 0.9D, 0D), 0.5D, 0.5D, 0.5D);
    for (EntityRef entity : scaffold.world().entitiesIn(top, (EntityRef candidate) -> candidate.has(EntityTrait.ENEMY))) {
      if (entity instanceof LivingRef mob) {
        AdaptApi.scheduler().runEntity(owner, () -> fire(owner, mob, scaffold.center(), false, scaffold));
        return;
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef scaffold = context(BlockRef.class);
    if (scaffold == null || !SCAFFOLDING.equals(scaffold.type()) || !(use.target() instanceof LivingRef mob)) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    if (!canBlockBreak(owner, scaffold.location()) || !ProtectionProbes.attemptBlockBreakProbe(owner, scaffold)) {
      return Outcome.MISSED;
    }
    armed.forget(scaffold);
    scaffold.setType(Id.minecraft("air"), true);
    Erasing.giveBack(owner, SCAFFOLDING, scaffold);
    int ticks = (int) (byLevel(getConfig().holdMillisByLevel, use.level()) / 50L);
    if (ArchitectDeclarations.registered()) {
      AdaptApi.scheduler().runEntity(mob, () -> {
        mob.addEffect(EffectInstance.of(SLOWNESS, ticks, getConfig().holdAmplifier).withIcon(false).withParticles(false));
        mob.addEffect(EffectInstance.of(AdaptIds.Effects.PINNED, ticks, 0));
        if (LayerPort.current().available()) {
          LayerPort.current().show(mob, LayerSpec.of(ROPE).forTicks(ticks));
        }
      });
      cue(scaffold.center(), FxCue.of(ArchitectDeclarations.Cues.ROPE_SNARE), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
          (FxEmitter fallback) -> {
          });
      return Outcome.INSTANT;
    }
    AdaptApi.scheduler().runEntity(mob, () -> mob.addEffect(EffectInstance.of(SLOWNESS, ticks, getConfig().holdAmplifier)));
    fx(scaffold.center(), FxPriority.COMBAT, FxKind.AESTHETIC, owner)
        .burst(Particles.CLOUD, 8, 0.4D)
        .sound(Sounds.BLOCK_TRIPWIRE_CLICK_ON, 0.8F, 0.8F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sneak-placed scaffolds collapse under hostile mobs and hold them where they fall.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a fallen mob is held at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hold mobs longer.")
    long[] holdMillisByLevel = {1_500L, 2_000L, 3_000L};
    @ConfigDoc(value = "Most armed scaffolds you keep at once at levels 1, 2 and 3.", impact = "Higher values set more pits.")
    int[] armedByLevel = {3, 4, 5};
    @ConfigDoc(value = "Slowness amplifier that holds the fallen mob, as a snare root.", impact = "Higher values hold mobs more firmly.")
    int holdAmplifier = 6;
  }
}
