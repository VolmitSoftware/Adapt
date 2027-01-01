package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeCleave;
import art.arcane.adapt.content.adaptation.axe.AxeShards;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryRigs;
import art.arcane.adapt.content.adaptation.discovery.SpeciesBank;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Discovery leading Axes, first ability: an axe hit on a creature of a species you have studied strikes every creature
 * of that species around it at the hit's full damage, and a killing hit carries its overkill into the next one.
 */
public final class PackCleave extends PairAbility<PackCleave.Config> {
  static final Id CUE = Id.adapt("discovery/pack_cleave");
  private static final Id SAWDUST = Id.minecraft("oak_planks");
  private static final Id SPLINTER_BLOCK = Id.minecraft("stripped_oak_log");
  private static final Vec3 SPLINTER = new Vec3(0.0625D, 0.0625D, 0.2D);

  /** The swing being spread, by attacker, from its first handler to the hit's last. */
  private final Map<UUID, Swing> swings = playerState();

  public PackCleave(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_axe"));
    requires(AxeCleave.ID);
    AxesKit.onCleave(this, this::cleaved);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(radius(level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().overkillShareByLevel, level), 0), 2);
    unlockLore(v, text("lore3"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.LOW, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef primary)
        || primary instanceof PlayerRef || e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.dealing()
        || AbilityDamage.fixed(e) || getActiveLevel(player) <= 0
        || AxesKit.sunderingCleave(player) == null || !AxesKit.countsAsAxe(player, player.inventory().mainHand())
        || !SpeciesBank.has(player, primary.type()) || !TargetRules.harmable(this, player, primary)) {
      return;
    }
    swings.remove(player.uuid());
    fire(player, primary, primary.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(e.entity() instanceof LivingRef primary)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    double reach = radius(level) + (capped(player, primary.type()) ? getConfig().cappedRadiusBonus : 0D);
    List<LivingRef> spread = kin(player, primary, reach, byLevel(getConfig().maxTargetsByLevel, level));
    swings.put(player.uuid(), new Swing(AdaptApi.clock().tick(), primary, spread, primary.health(), level));
    return Outcome.QUIET;
  }

  /**
   * The swing's Sundering Cleave: lands the spread once the arc is known and before it strikes. On a mutated Axes line
   * Sundering Cleave stands in for Cleave, so every spreading swing passes here.
   */
  private void cleaved(PlayerRef player, SunderingCleave.Cleave cleave) {
    Swing swing = current(player);
    if (swing == null || !swing.primary().uuid().equals(cleave.primary().uuid()) || cleave.hit().isCancelled()) {
      return;
    }
    swings.remove(player.uuid());
    Map<UUID, Double> arc = new ConcurrentHashMap<>();
    for (LivingRef target : cleave.arcTargets()) {
      arc.put(target.uuid(), cleave.arcDamage());
    }
    deliver(player, swing, cleave.hit(), arc);
  }

  /**
   * Brings each creature of the spread up to the hit's full damage, past the share Sundering Cleave's arc already gives
   * it, and carries a kill's overkill into the nearest studied creature of the species.
   */
  private void deliver(PlayerRef player, Swing swing, EntityDamageByEntityEvent hit, Map<UUID, Double> arc) {
    double full = hit.damage();
    Loc from = FxAnchors.contact(swing.primary(), player.location());
    boolean lead = true;
    for (LivingRef target : swing.spread()) {
      double owed = full - arc.getOrDefault(target.uuid(), 0D);
      if (owed > 0D) {
        strike(player, target, owed);
      }
      show(player, target, from, false, lead);
      lead = false;
    }
    double overkill = hit.finalDamage() - swing.healthBefore();
    if (overkill > 0D) {
      LivingRef next = next(player, swing.primary());
      if (next != null) {
        strike(player, next, overkill * byLevel(getConfig().overkillShareByLevel, swing.level()));
        show(player, next, from, true, lead);
      }
    }
  }

  private void strike(PlayerRef player, LivingRef target, double damage) {
    AdaptApi.scheduler().runEntity(target, () -> {
      if (target.isValid() && !target.isDead() && TargetRules.harmable(this, player, target)) {
        AbilityDamage.deal(target, damage, player);
      }
    });
  }

  /** Creatures of the primary's species within {@code reach} of it that a spread may touch, nearest first. */
  List<LivingRef> kin(PlayerRef player, LivingRef primary, double reach, int cap) {
    Vec3 at = primary.location().position();
    List<LivingRef> kin = new ArrayList<>();
    for (LivingRef other : AxesKit.around(player, primary.location(), reach)) {
      if (!other.uuid().equals(primary.uuid()) && other.type().equals(primary.type()) && spreadable(player, other)) {
        kin.add(other);
      }
    }
    kin.sort(Comparator.comparingDouble((LivingRef other) -> other.location().position().distanceSquared(at)));
    return kin.size() > cap ? List.copyOf(kin.subList(0, cap)) : kin;
  }

  /** The nearest creature of the primary's species within the overkill reach that the carry may strike. */
  private @Nullable LivingRef next(PlayerRef player, LivingRef primary) {
    List<LivingRef> kin = kin(player, primary, getConfig().overkillReach, 1);
    return kin.isEmpty() ? null : kin.get(0);
  }

  private boolean spreadable(PlayerRef player, LivingRef other) {
    return !other.isDead() && !TargetRules.claimed(other) && TargetRules.harmable(this, player, other);
  }

  private void show(PlayerRef player, LivingRef target, Loc from, boolean carry, boolean lead) {
    Loc at = FxAnchors.contact(target, from);
    Vec3 away = at.position().subtract(from.position());
    FxArgs args = FxArgs.builder().vector("from", from.position()).flag("carry", carry).flag("lead", lead).build();
    cue(at, new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      DiscoveryRigs.crack(fx, SAWDUST, carry ? 4 : 8, 0D, 0D, 0D, 0.25D);
      fx.particle(Particles.dust(SkillMaterial.DISCOVERY_BRASS, 0.6F), 1, 0D, 0D, 0D, 0D, 0D);
      int splinters = carry ? 3 : 2;
      AxeShards.blocks(this, player, at, away, SPLINTER_BLOCK, splinters, SPLINTER, 0.6D, 0.9D, 16);
      AxeShards.pack(this, player, at, away, PackLook.SHARD, carry ? SkillMaterial.AXES_AMBER : SkillMaterial.AXES_BARK,
          splinters, SPLINTER, 0.6D, 0.9D, 4, 6);
      if (lead) {
        fx.sound(Sounds.ITEM_AXE_STRIP, 0.7F, 1.0F);
      }
    });
  }

  private @Nullable Swing current(PlayerRef player) {
    Swing swing = swings.get(player.uuid());
    return swing != null && swing.tick() == AdaptApi.clock().tick() ? swing : null;
  }

  private boolean capped(PlayerRef player, Id species) {
    DiscoveryFieldNotes notes = PairAbility.owned(DiscoveryFieldNotes.ID, DiscoveryFieldNotes.class);
    return notes != null && notes.capped(player, species);
  }

  double radius(int level) {
    return Math.max(0D, byLevel(getConfig().radiusByLevel, level));
  }

  @Override
  public void unregister() {
    swings.clear();
    super.unregister();
  }

  /** One spreading swing: its tick, struck creature, spread, the struck creature's health before and the level. */
  private record Swing(long tick, LivingRef primary, List<LivingRef> spread, double healthBefore, int level) {
  }

  @ConfigDescription("Axe hits on a studied species strike every creature of that species around the target at full damage, and a kill carries its overkill on.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far around the struck creature its kin are hit, in blocks, at levels 1, 2 and 3.", impact = "Higher values reach more of a pack.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Blocks added to the reach when your bank on the species is at its cap.", impact = "Higher values reward a fully studied species more.")
    double cappedRadiusBonus = 1D;
    @ConfigDoc(value = "Most creatures one swing spreads to at levels 1, 2 and 3.", impact = "Higher values clear bigger packs per swing.")
    int[] maxTargetsByLevel = {4, 6, 8};
    @ConfigDoc(value = "Share of a killing hit's overkill carried into the next creature at levels 1, 2 and 3.", impact = "Higher values carry more of a big hit on.")
    double[] overkillShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How far from the kill the overkill finds its next creature, in blocks.", impact = "Higher values carry the overkill farther.")
    double overkillReach = 4D;
  }
}
