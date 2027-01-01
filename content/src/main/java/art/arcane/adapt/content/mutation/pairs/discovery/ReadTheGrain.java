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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeShards;
import art.arcane.adapt.content.adaptation.axe.AxeSunder;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.discovery.InsightReads;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Discovery leading Axes, second ability: an axe hit on a creature you have just read lands every Sundering Cleave
 * shred stack at once, and the shred lasts longer.
 */
public final class ReadTheGrain extends PairAbility<ReadTheGrain.Config> {
  static final Id CUE = Id.adapt("discovery/read_the_grain");
  private static final int TRACKED = 512;
  private static final Id FLECK_BLOCK = Id.minecraft("iron_block");
  private static final Vec3 FLECK = new Vec3(0.08D, 0.02D, 0.08D);

  /** Attacker and target, each mapped to when that target may be read open again by that attacker. */
  private final Map<String, Long> readyAt = new ConcurrentHashMap<>();
  /** A melee read hit waiting for its swing's Sundering Cleave, by attacker. */
  private final Map<UUID, Pending> pending = playerState();
  /** Targets opened by a read hit, with who opened them, the stacks they reached and until when. */
  private final Map<UUID, Grain> grains = new ConcurrentHashMap<>();
  private final Subscription throwHits;

  public ReadTheGrain(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_chestplate"));
    requires(AxeSunder.ID);
    AxesKit.onCleave(this, this::cleaved);
    throwHits = Worldsplitter.onHit(this::thrownHit);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(shredTicks(level) * 50L, 0), 1);
    statLore(v, getConfig().playerMaxStacks, 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.dealing() || AbilityDamage.fixed(e)
        || !AxesKit.countsAsAxe(player, player.inventory().mainHand())) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    if (level >= getConfig().bonusLevel && opened(player, target)) {
      e.setDamage(e.damage() * (1D + getConfig().cappedDamageBonus));
    }
    if (AxesKit.sunderingCleave(player) != null && readable(player, target)) {
      pending.put(player.uuid(), new Pending(AdaptApi.clock().tick(), target.uuid()));
    }
  }

  /**
   * The read hit's swing: lands the stacks after Sundering Cleave's own stack so its shorter decay does not win. On a
   * mutated Axes line Sundering Cleave stands in for Sunder, so every melee read hit passes here.
   */
  private void cleaved(PlayerRef player, SunderingCleave.Cleave cleave) {
    Pending waiting = pending.remove(player.uuid());
    if (waiting == null || waiting.tick() != AdaptApi.clock().tick() || !waiting.target().equals(cleave.primary().uuid())
        || cleave.hit().isCancelled()) {
      return;
    }
    fire(player, cleave.primary(), cleave.primary().location(), false, new Hit(cleave.primary(), cleave.arcTargets()));
  }

  private void thrownHit(PlayerRef owner, LivingRef target, Worldsplitter.Phase phase, boolean killed) {
    if (!isRuntimeRegistered() || phase != Worldsplitter.Phase.OUTBOUND || killed || getActiveLevel(owner) <= 0
        || !readable(owner, target)) {
      return;
    }
    fire(owner, target, target.location(), false, new Hit(target, List.of()));
  }

  @Override
  public Outcome run(BlockUse use) {
    Hit hit = context(Hit.class);
    SunderingCleave cleave = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    if (hit == null || cleave == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    LivingRef target = hit.target();
    int level = use.level();
    boolean versus = target instanceof PlayerRef;
    int ticks = shredTicks(level);
    if (!cleave.applyStacks(player, target, versus ? getConfig().playerMaxStacks : Integer.MAX_VALUE, ticks)) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().millis();
    long cooldown = versus ? getConfig().playerCooldownMillis : getConfig().targetCooldownMillis;
    if (readyAt.size() >= TRACKED) {
      readyAt.values().removeIf((Long at) -> at <= now);
    }
    readyAt.put(key(player, target), now + cooldown);
    HudStatus.cooldown(player, this, cooldown);
    int stacks = cleave.stacks(player, target);
    if (!versus) {
      grains.put(target.uuid(), new Grain(player.uuid(), stacks, now + ticks * 50L));
      if (level >= getConfig().arcLevel && getConfig().arcStacks > 1) {
        for (LivingRef struck : hit.arc()) {
          if (!(struck instanceof PlayerRef) && !struck.isDead()) {
            cleave.shred(player, struck, getConfig().arcStacks - 1);
          }
        }
      }
    }
    show(player, target, stacks);
    return Outcome.QUIET;
  }

  /** Read within the window, not on its cooldown, and a creature the player may hurt. */
  private boolean readable(PlayerRef player, LivingRef target) {
    if (target.isDead() || !TargetRules.harmable(this, player, target)
        || !InsightReads.readWithin(player, target, getConfig().windowMillis)) {
      return false;
    }
    Long ready = readyAt.get(key(player, target));
    return ready == null || AdaptApi.clock().millis() >= ready;
  }

  /** Whether the target still holds every stack this player's read hit put on it. */
  private boolean opened(PlayerRef player, LivingRef target) {
    Grain grain = grains.get(target.uuid());
    if (grain == null || !grain.player().equals(player.uuid())) {
      return false;
    }
    if (AdaptApi.clock().millis() > grain.until()) {
      grains.remove(target.uuid(), grain);
      return false;
    }
    SunderingCleave cleave = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    return cleave != null && cleave.stacks(player, target) >= grain.stacks();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    if (grains.remove(e.entity().uuid()) != null) {
      SunderingCleave cleave = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
      if (cleave != null) {
        cleave.reset(e.entity());
      }
    }
  }

  private void show(PlayerRef player, LivingRef target, int stacks) {
    Loc at = FxAnchors.contact(target, player.location());
    Vec3 away = at.position().subtract(player.location().position());
    cue(at, new FxCue(CUE, FxArgs.builder().integer("stacks", stacks).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        player, (FxEmitter fx) -> {
          fx.particle(Particles.dust(SkillMaterial.AXES_STEEL, 0.6F), 2 + stacks, 0D, 0D, 0D, 0.2D, 0D);
          fx.particle(Particles.dust(SkillMaterial.DISCOVERY_BRASS, 0.6F), 1, 0D, 0D, 0D, 0D, 0D);
          AxeShards.blocks(this, player, at, away, FLECK_BLOCK, Math.min(4, stacks), FLECK, 0.5D, 1.0D, 16);
          AxeShards.pack(this, player, at, away, PackLook.SHARD, SkillMaterial.AXES_STEEL, Math.min(4, stacks), FLECK,
              0.5D, 1.0D, 4, 6);
          fx.sound(Sounds.ENTITY_ITEM_BREAK, 0.6F, 0.6F);
        });
  }

  private static String key(PlayerRef player, LivingRef target) {
    return player.uuid() + ":" + target.uuid();
  }

  int shredTicks(int level) {
    return Math.max(1, byLevel(getConfig().shredTicksByLevel, level));
  }

  @Override
  public void unregister() {
    throwHits.cancel();
    readyAt.clear();
    grains.clear();
    super.unregister();
  }

  /** A melee read hit on {@code target} this tick, waiting for its swing's Sundering Cleave. */
  private record Pending(long tick, UUID target) {
  }

  /** A read hit: its target and the arc its swing struck. */
  private record Hit(LivingRef target, List<LivingRef> arc) {
  }

  /** A target a read hit opened: by whom, the stacks it reached and until when the bonus may apply. */
  private record Grain(UUID player, int stacks, long until) {
  }

  @ConfigDescription("Read a creature, and your next axe hit on it lands every Sundering Cleave stack at once.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after an Insight read the next axe hit opens the target, in milliseconds.", impact = "Higher values give more time between the read and the hit.")
    long windowMillis = 8000L;
    @ConfigDoc(value = "How long the read hit's shred lasts at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the armor open longer.")
    int[] shredTicksByLevel = {160, 200, 240};
    @ConfigDoc(value = "Level from which the read hit's arc targets take extra shred.", impact = "Lower values give the arc shred sooner.")
    int arcLevel = 2;
    @ConfigDoc(value = "Shred stacks each arc target of the read hit ends the swing with.", impact = "Higher values open the whole pack faster.")
    int arcStacks = 2;
    @ConfigDoc(value = "Level from which your axe deals more damage to a read target at full shred.", impact = "Lower values give the bonus sooner.")
    int bonusLevel = 3;
    @ConfigDoc(value = "Extra axe damage on a read target while it holds the full shred, as a fraction.", impact = "Higher values finish opened targets faster.")
    double cappedDamageBonus = 0.2D;
    @ConfigDoc(value = "Most shred stacks a read hit lands on a player.", impact = "Higher values make the read stronger in PvP.")
    int playerMaxStacks = 2;
    @ConfigDoc(value = "How long before one creature can be read open again by the same player, in milliseconds.", impact = "Higher values make the read rarer on one target.")
    long targetCooldownMillis = 12000L;
    @ConfigDoc(value = "How long before one player can be read open again by the same player, in milliseconds.", impact = "Higher values make the read rarer in PvP.")
    long playerCooldownMillis = 15000L;
  }
}
