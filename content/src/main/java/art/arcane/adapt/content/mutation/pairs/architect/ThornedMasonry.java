package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.content.adaptation.architect.ArchitectMarks;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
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

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Architect leading Tragoul, first ability: blocks you placed recently carry thorns. A hostile touching one takes damage
 * every second, and you heal part of what it loses.
 */
public final class ThornedMasonry extends PairAbility<ThornedMasonry.Config> {
  private final PlacedBlocks placed = new PlacedBlocks(256);

  public ThornedMasonry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sweet_berries"));
    setInterval(1000);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 1), 2);
    statLore(v, Format.pc(byLevel(getConfig().healShareByLevel, level), 0), 3);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      placed.record(e.player(), e.block());
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    placed.forget(e.player().uuid());
  }

  @Override
  public void onTick() {
    if (placed.isEmpty()) {
      return;
    }
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && getActiveLevel(player) > 0) {
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    List<BlockRef> recent = placed.recent(owner.uuid(), byLevel(getConfig().windowMillisByLevel, use.level()));
    double damage = byLevel(getConfig().damageByLevel, use.level());
    double share = byLevel(getConfig().healShareByLevel, use.level());
    Set<UUID> struck = new HashSet<>();
    for (int index = 0; index < recent.size() && index < getConfig().maxBlocksChecked; index++) {
      BlockRef block = recent.get(index);
      Box touch = Box.around(block.center().position(), 0.8D, 1.3D, 0.8D);
      for (EntityRef entity : block.world().entitiesIn(touch, (EntityRef candidate) -> candidate.has(EntityTrait.ENEMY))) {
        if (!(entity instanceof LivingRef mob) || mob.isDead() || !struck.add(mob.uuid()) || !canDamageTarget(owner, mob)) {
          continue;
        }
        AdaptApi.scheduler().runEntity(mob, () -> {
          double before = mob.health();
          AbilityDamage.repeat(mob, damage, owner);
          double lost = Math.max(0D, before - mob.health());
          if (lost > 0D) {
            AdaptApi.scheduler().runEntity(owner, () -> owner.heal(lost * share));
            ArchitectMarks.stroke(owner, getId().toString(), mob.uuid().toString(), mob.location().add(0D, 1D, 0D),
                owner.location().add(0D, 1D, 0D), Rgb.of(0xC03030), 10);
          }
          cue(mob.location().add(0D, 1D, 0D), FxCue.of(ArchitectDeclarations.Cues.THORN_PRICK), FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> fallback.burst(Particles.DAMAGE_INDICATOR, 3, 0.3D));
        });
      }
    }
    return struck.isEmpty() ? Outcome.MISSED : Outcome.INSTANT;
  }

  @ConfigDescription("Hostiles touching your recent blocks take damage each second and you heal part of it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a placed block carries thorns at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep older builds thorned.")
    long[] windowMillisByLevel = {60_000L, 120_000L, 180_000L};
    @ConfigDoc(value = "Damage a second to a touching hostile at levels 1, 2 and 3.", impact = "Higher values hurt more.")
    double[] damageByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Share of the damage you heal at levels 1, 2 and 3.", impact = "Higher values heal you more.")
    double[] healShareByLevel = {0.25D, 0.4D, 0.5D};
    @ConfigDoc(value = "Most of your newest blocks checked each second.", impact = "Higher values cover bigger builds at more cost.")
    int maxBlocksChecked = 48;
  }
}
