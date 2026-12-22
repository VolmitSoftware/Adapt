package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.GrapplingLine;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Crafting, second ability: the metal in a Grappling Line's recipe sets its tier, and the tier sets how
 * far it reaches and how many hooks a jump gets for free. A line that rolled Masterwork never wears. From level 2 the
 * line hooks creatures; at level 3 you can hook again while reeling.
 */
public final class ForgedLine extends PairAbility<ForgedLine.Config> {
  private static final Id CUE_LINE = Id.adapt("agility/forged_line");
  private static final int NETHERITE = 3;
  private static final double ARRIVAL = 1.5D;

  /** What the reel that just started was made of, read by {@link #run}. */
  private record Reel(int tier, boolean free, boolean creature) {
  }

  private final Map<UUID, Reel> reels = playerState();
  private final Map<UUID, Boolean> freed = playerState();
  private final Map<UUID, Long> creatureAt = playerState();

  public ForgedLine(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fishing_rod"));
    requires(Skyrunner.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(reach(NETHERITE), 0), 1);
    statLore(v, Format.f(Math.min(getConfig().maxFreeHooks, getConfig().freeHooksByTier[NETHERITE] + extraHooks(level)), 0), 2);
    statLore(v, Format.f(getConfig().creatureHookLevel, 0), 3);
    statLore(v, Format.f(getConfig().rehookLevel, 0), 4);
  }

  @Override
  protected void onRuntimeActivated() {
    Skyrunner.grappleHook(getId(), new Skyrunner.GrappleHook() {
      @Override
      public double reachBonus(PlayerRef p) {
        return reach(p);
      }

      @Override
      public boolean freeHook(PlayerRef p) {
        return takeFreeHook(p);
      }

      @Override
      public boolean skipDurability(PlayerRef p, ItemRef line) {
        return skips(p, line);
      }

      @Override
      public boolean hookEntity(PlayerRef p, LivingRef target) {
        return mayHookCreature(p, target);
      }

      @Override
      public boolean rehook(PlayerRef p) {
        return rehooks(p);
      }

      @Override
      public void reelStarted(PlayerRef p, Loc arrival) {
        started(p, arrival);
      }
    });
  }

  @Override
  public void unregister() {
    Skyrunner.grappleHook(getId(), null);
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    reels.remove(id);
    freed.remove(id);
    creatureAt.remove(id);
  }

  private boolean active(PlayerRef p) {
    return getActiveLevel(p) > 0 && requirementsMet(p);
  }

  /** The metal tier of the Grappling Line in the main hand, 0 iron to 3 netherite, or -1 when it holds none. */
  private static int tier(PlayerRef p) {
    ItemRef hand = p.inventory().mainHand();
    if (!GrapplingLine.ITEM.is(hand)) {
      return -1;
    }
    Integer stamped = hand.data().get(GrapplingLine.LINE_TIER);
    return stamped == null ? 0 : Math.max(0, Math.min(NETHERITE, stamped));
  }

  private double reach(int tier) {
    return getConfig().reachByTier[Math.max(0, Math.min(NETHERITE, tier))];
  }

  double reach(PlayerRef p) {
    int tier = tier(p);
    return tier < 0 || !active(p) ? 0D : reach(tier);
  }

  private int extraHooks(int level) {
    return level >= getConfig().extraHookAtLevel ? 1 : 0;
  }

  /** Free hooks this airtime: the tier's, plus one from the extra-hook level, at most {@code maxFreeHooks}. */
  int freeHooks(PlayerRef p) {
    int tier = tier(p);
    if (tier < 0 || !active(p)) {
      return 0;
    }
    return Math.min(getConfig().maxFreeHooks, getConfig().freeHooksByTier[tier] + extraHooks(getActiveLevel(p)));
  }

  boolean takeFreeHook(PlayerRef p) {
    boolean taken = AgilityMoves.Airtime.take(p, getId(), freeHooks(p));
    if (taken) {
      freed.put(p.uuid(), true);
    }
    return taken;
  }

  boolean skips(PlayerRef p, ItemRef line) {
    return active(p) && CraftingMasterwork.bonusDurability(line) > 0;
  }

  boolean rehooks(PlayerRef p) {
    return active(p) && getActiveLevel(p) >= getConfig().rehookLevel;
  }

  boolean mayHookCreature(PlayerRef p, LivingRef target) {
    if (!active(p) || getActiveLevel(p) < getConfig().creatureHookLevel || !pullable(p, target)) {
      return false;
    }
    Long last = creatureAt.get(p.uuid());
    return last == null || AgilityMoves.now() - last >= getConfig().creatureHookCooldownMillis / 50L;
  }

  /** Mobs only: never a villager, golem, mount, pet, name-tagged mob or boss, and only where the player may act. */
  private boolean pullable(PlayerRef p, EntityRef target) {
    if (!(target instanceof MobRef) || target.uuid().equals(p.uuid()) || target.tameOwner() != null
        || target.has(EntityTrait.VILLAGER) || target.has(EntityTrait.GOLEM) || target.has(EntityTrait.BOSS)
        || target.has(EntityTrait.HORSE) || target.vehicle() != null || !target.passengers().isEmpty()) {
      return false;
    }
    String name = target.customName();
    if (name != null && !name.isEmpty()) {
      return false;
    }
    Loc at = target.location();
    return canInteract(p, at) && checkRegion(p, at) && checkRegion(p, p.location());
  }

  void started(PlayerRef p, Loc arrival) {
    if (!active(p)) {
      return;
    }
    int tier = Math.max(0, tier(p));
    boolean free = freed.remove(p.uuid()) != null;
    LivingRef creature = getActiveLevel(p) >= getConfig().creatureHookLevel ? creatureAt(p, arrival) : null;
    if (creature != null) {
      pull(p, creature);
    } else if (tier == 1 && getConfig().goldReelBoost > 0D) {
      boost(p, arrival);
    }
    reels.put(p.uuid(), new Reel(tier, free, creature != null));
    fire(p, creature, arrival, false);
  }

  /** The creature the line hooked: one that may be hooked with its middle at the anchor point. */
  private @Nullable LivingRef creatureAt(PlayerRef p, Loc arrival) {
    Vec3 at = arrival.position();
    double radius = getConfig().anchorRadius;
    LivingRef best = null;
    double nearest = radius * radius;
    for (EntityRef entity : arrival.world().entitiesIn(new Box(at.x(), at.y(), at.z(), at.x(), at.y(), at.z()).expand(radius + 1D),
        (EntityRef candidate) -> candidate instanceof LivingRef && mayHookCreature(p, (LivingRef) candidate))) {
      LivingRef living = (LivingRef) entity;
      double distance = living.location().add(0D, living.height() * 0.5D, 0D).position().subtract(at).lengthSquared();
      if (distance <= nearest) {
        nearest = distance;
        best = living;
      }
    }
    return best;
  }

  /** A small creature lands at the runner's feet; a large one stays and the reel brings the runner to melee reach. */
  private void pull(PlayerRef p, LivingRef creature) {
    creatureAt.put(p.uuid(), AgilityMoves.now());
    HudStatus.cooldown(p, this, getConfig().creatureHookCooldownMillis);
    if (creature.width() > getConfig().maxPulledWidth) {
      return;
    }
    Loc feet = p.location();
    AdaptApi.scheduler().runEntity(creature, () -> SafeTeleport.moveEntity(this, p, creature, feet));
  }

  /** The gold line reels faster: a little extra speed toward the anchor for as long as the reel runs. */
  private void boost(PlayerRef p, Loc arrival) {
    int[] ticks = {0};
    TaskHandle[] task = {null};
    task[0] = AdaptApi.scheduler().repeatEntity(p, () -> {
      Vec3 toward = arrival.position().subtract(p.location().add(0D, p.height() * 0.5D, 0D).position());
      ticks[0]++;
      if (ticks[0] > getConfig().boostTicks || toward.length() <= ARRIVAL || !p.isOnline()) {
        if (task[0] != null) {
          task[0].cancel();
        }
        return;
      }
      p.setVelocity(p.velocity().add(toward.normalize().multiply(getConfig().goldReelBoost)));
    }, 1L, 1L, () -> {
    });
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc arrival = use.at();
    Reel reel = reels.remove(player.uuid());
    if (arrival == null || reel == null) {
      return Outcome.MISSED;
    }
    Vec3 anchor = arrival.position();
    cue(player, new FxCue(CUE_LINE, FxArgs.builder().vector("anchor", anchor).number("tier", reel.tier())
            .flag("free", reel.free()).flag("creature", reel.creature()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          Vec3 span = anchor.subtract(player.location().add(0D, 1D, 0D).position());
          fx.line(reel.free() ? Particles.END_ROD : Particles.CRIT, span.x(), span.y(), span.z(), 8);
          fx.sound(Sounds.ENTITY_FISHING_BOBBER_THROW, 0.5F, 1.4F);
        });
    return Outcome.QUIET;
  }

  @ConfigDescription("The metal a Grappling Line is crafted from sets its reach and free hooks; a Masterwork line never wears, and higher levels hook creatures and re-hook mid-swing.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra reach in blocks by line tier: iron, gold, diamond, netherite.", impact = "Higher values let each metal hook farther.")
    double[] reachByTier = {4D, 6D, 10D, 16D};
    @ConfigDoc(value = "Free hooks per airtime by line tier: iron, gold, diamond, netherite.", impact = "Higher values give more swings per jump before charges are spent.")
    int[] freeHooksByTier = {0, 0, 1, 2};
    @ConfigDoc(value = "Extra speed per tick a gold line adds while reeling, about half again the base reel.", impact = "Higher values reel a gold line in faster.")
    double goldReelBoost = 0.3D;
    @ConfigDoc(value = "Most ticks a gold line's extra reel speed runs.", impact = "Higher values keep the boost through longer reels.")
    int boostTicks = 60;
    @ConfigDoc(value = "Ability level from which one more free hook is added.", impact = "Lower values give the extra hook sooner.")
    int extraHookAtLevel = 2;
    @ConfigDoc(value = "Most free hooks one airtime can hold.", impact = "Higher values allow longer swing chains.")
    int maxFreeHooks = 3;
    @ConfigDoc(value = "Ability level from which the line hooks creatures.", impact = "Lower values unlock creature hooks sooner.")
    int creatureHookLevel = 2;
    @ConfigDoc(value = "Ability level from which a reel can be hooked again.", impact = "Lower values unlock mid-reel hooks sooner.")
    int rehookLevel = 3;
    @ConfigDoc(value = "Milliseconds before the line can hook another creature.", impact = "Higher values slow creature hooks.")
    long creatureHookCooldownMillis = 6_000L;
    @ConfigDoc(value = "Widest creature in blocks that is reeled to your feet instead of reeling you to it.", impact = "Higher values pull bigger creatures.")
    double maxPulledWidth = 0.8D;
    @ConfigDoc(value = "Blocks from the anchor point within which a creature counts as the one hooked.", impact = "Higher values forgive a sloppier aim.")
    double anchorRadius = 0.6D;
  }
}
