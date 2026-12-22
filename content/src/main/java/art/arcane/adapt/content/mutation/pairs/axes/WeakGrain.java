package art.arcane.adapt.content.mutation.pairs.axes;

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
import art.arcane.adapt.content.adaptation.axe.AxeShards;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.discovery.SpeciesBank;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Discovery, first ability: the first axe hit, swing or arc, on each creature of a species the player
 * has Field Notes on lands the full Sunder shred at once and hits harder. Each creature opens once per fight.
 */
public final class WeakGrain extends PairAbility<WeakGrain.Config> {
  private static final int TRACKED = 1024;
  private static final Id FLECK_BLOCK = Id.minecraft("stripped_oak_log");
  private static final Vec3 FLECK = new Vec3(0.08D, 0.02D, 0.08D);

  /** Per creature, each player who opened it and the tick they last fought it. */
  private final Map<UUID, Map<UUID, Long>> opened = new ConcurrentHashMap<>();
  /** Arc targets this swing opened, waiting for the arc strike their bonus rides on. */
  private final Map<UUID, ArcBonus> arcBonus = new ConcurrentHashMap<>();
  /** The tick each player's swing last raised its struck creature; its arc already carries that raise. */
  private final Map<UUID, Long> raisedAt = playerState();

  public WeakGrain(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stripped_oak_log"));
    AxesKit.onCleave(this, this::cleaved);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(bonus(level), 0), 1);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef defender && e.damager() instanceof LivingRef attacker) {
      touch(defender, attacker);
      return;
    }
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || target instanceof PlayerRef) {
      return;
    }
    if (AbilityDamage.dealing()) {
      ArcBonus waiting = arcBonus.remove(target.uuid());
      if (waiting != null && waiting.owner().equals(player.uuid()) && AdaptApi.clock().tick() <= waiting.untilTick()) {
        e.setDamage(e.damage() * (1D + waiting.bonus()));
      }
      touch(player, target);
      return;
    }
    if (e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.fixed(e)
        || !AxesKit.countsAsAxe(player, player.inventory().mainHand())) {
      return;
    }
    if (!opens(player, target) || !fire(player, target, target.location(), false, new Opening(target, e, false))) {
      touch(player, target);
    }
  }

  private void cleaved(PlayerRef player, SunderingCleave.Cleave cleave) {
    if (cleave.hit().isCancelled()) {
      return;
    }
    Long raised = raisedAt.get(player.uuid());
    boolean carried = raised != null && raised == AdaptApi.clock().tick();
    for (LivingRef struck : cleave.arcTargets()) {
      if (opens(player, struck)) {
        fire(player, struck, struck.location(), false, new Opening(struck, null, carried));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Opening opening = context(Opening.class);
    if (opening == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    LivingRef target = opening.target();
    double bonus = bonus(use.level());
    if (opening.hit() != null) {
      opening.hit().setDamage(opening.hit().damage() * (1D + bonus));
      raisedAt.put(player.uuid(), AdaptApi.clock().tick());
    } else if (!opening.carried()) {
      arcBonus.put(target.uuid(), new ArcBonus(player.uuid(), bonus, AdaptApi.clock().tick() + getConfig().arcWindowTicks));
    }
    SunderingCleave cleave = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    if (cleave != null) {
      cleave.applyStacks(player, target, Integer.MAX_VALUE, getConfig().shredTicks);
    }
    open(player, target);
    addStat(player, "axes.weak-grain.opened", 1);
    show(player, target);
    return Outcome.QUIET;
  }

  /** A non-player creature the player may hurt, of a noted species, that this player has not opened this fight. */
  boolean opens(PlayerRef player, LivingRef target) {
    if (target instanceof PlayerRef || target.isDead() || !TargetRules.harmable(this, player, target)
        || !SpeciesBank.has(player, target.type())) {
      return false;
    }
    Map<UUID, Long> by = opened.get(target.uuid());
    Long last = by == null ? null : by.get(player.uuid());
    return last == null || AdaptApi.clock().tick() - last >= resetTicks();
  }

  private void open(PlayerRef player, LivingRef target) {
    long now = AdaptApi.clock().tick();
    if (opened.size() >= TRACKED) {
      opened.values().removeIf((Map<UUID, Long> by) -> {
        by.values().removeIf((Long at) -> now - at >= resetTicks());
        return by.isEmpty();
      });
    }
    opened.computeIfAbsent(target.uuid(), (UUID id) -> new ConcurrentHashMap<>()).put(player.uuid(), now);
  }

  /** Keeps an opened creature's fight going while the player and it still trade blows. */
  private void touch(PlayerRef player, LivingRef creature) {
    Map<UUID, Long> by = opened.get(creature.uuid());
    if (by == null) {
      return;
    }
    long now = AdaptApi.clock().tick();
    by.computeIfPresent(player.uuid(), (UUID id, Long at) -> now - at >= resetTicks() ? at : now);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    opened.remove(e.entity().uuid());
    arcBonus.remove(e.entity().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    opened.remove(e.entity().uuid());
    arcBonus.remove(e.entity().uuid());
  }

  /** The grain line on the creature, then the crack: brass for the read, steel flecks for the split. */
  private void show(PlayerRef player, LivingRef target) {
    Loc at = FxAnchors.contact(target, player.location());
    Vec3 away = at.position().subtract(player.location().position());
    FxArgs args = FxArgs.builder().number("height", target.height()).integer("crack", getConfig().crackTick).build();
    AxeShards.pack(this, player, at, away, PackLook.SHARD, SkillMaterial.DISCOVERY_BRASS, 3, FLECK, 0.5D, 1.0D, 4, 6);
    cue(at, new FxCue(AxesDeclarations.CUE_WEAK_GRAIN, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          fx.particle(Particles.dust(SkillMaterial.DISCOVERY_BRASS, 0.5F), 4, 0D, target.height() * 0.3D, 0D, 0D, 0D);
          fx.particle(Particles.dust(SkillMaterial.AXES_STEEL, 0.6F), 3, 0D, 0D, 0D, 0.15D, 0D);
          AxeShards.blocks(this, player, at, away, FLECK_BLOCK, 3, FLECK, 0.5D, 1.0D, 16);
          fx.sound(Sounds.ITEM_AXE_STRIP, 0.8F, 0.8F);
        });
  }

  private long resetTicks() {
    return Math.max(1L, getConfig().combatResetMillis / 50L);
  }

  double bonus(int level) {
    return Math.max(0D, byLevel(getConfig().bonusByLevel, level));
  }

  @Override
  public void unregister() {
    opened.clear();
    arcBonus.clear();
    super.unregister();
  }

  /**
   * A creature about to be opened, with the melee hit to raise, or null for an arc target; {@code carried} when the
   * arc's damage already grew with the raised struck creature.
   */
  private record Opening(LivingRef target, EntityDamageByEntityEvent hit, boolean carried) {
  }

  /** The raise an arc target's strike takes from the player who opened it, until the tick it lapses. */
  private record ArcBonus(UUID owner, double bonus, long untilTick) {
  }

  @ConfigDescription("Your first axe hit on each creature of a species you have notes on lands the full Sunder shred at once and hits harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage of the opening hit at levels 1, 2 and 3, as a fraction.", impact = "Higher values make the first swing into a pack hit harder.")
    double[] bonusByLevel = {0.25D, 0.5D, 0.75D};
    @ConfigDoc(value = "How long a creature must go without trading hits with you before it can be opened again, in milliseconds.", impact = "Lower values let the opener land more often on one creature.")
    long combatResetMillis = 10_000L;
    @ConfigDoc(value = "How long the full shred of an opening lasts, in ticks.", impact = "Higher values keep the armor open longer.")
    int shredTicks = 120;
    @ConfigDoc(value = "Ticks an arc target's raise waits for its arc strike.", impact = "Higher values tolerate a slower server; the raise is spent on the first strike either way.")
    int arcWindowTicks = 2;
    @ConfigDoc(value = "Tick of the cue at which the grain line cracks.", impact = "Higher values trace the grain longer before the split.")
    int crackTick = 10;
  }
}
