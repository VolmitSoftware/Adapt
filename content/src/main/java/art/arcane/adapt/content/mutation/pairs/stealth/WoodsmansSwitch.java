package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeSunder;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.StealthUnseen;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Stealth leading Axes, second ability: a Decoy Swap with an axe in your main hand opens a short window in which your
 * first axe swing is a full turn that hits every creature that was on the decoy, counted as unseen.
 */
public final class WoodsmansSwitch extends PairAbility<WoodsmansSwitch.Config> {
  private static final double BODY_HEIGHT = 1D;
  private final Map<UUID, Pending> pending = playerState();
  private final Map<UUID, Window> windows = playerState();
  private Subscription decoyHook = Subscription.NONE;

  /** The creatures on the standing decoy when the swap key was pressed. */
  private record Pending(UUID anchor, List<MobRef> mobs) {
  }

  /** The creatures a swap handed to {@link #run}. */
  private record Switched(List<MobRef> mobs) {
  }

  /** The swing the swap opened: who it may hit and until when. */
  private record Window(long until, List<MobRef> mobs, int level) {
  }

  public WoodsmansSwitch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stripped_acacia_log"));
    requires(PhantomDecoy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().arcDamageByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().windowMillis, 1), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    decoyHook = PhantomDecoy.onDecoy(new PhantomDecoy.DecoyListener() {
      @Override
      public void swapped(PlayerRef owner, EntityRef anchor, Loc from, Loc to) {
        arrived(owner, anchor, to);
      }
    });
  }

  @Override
  public void unregister() {
    decoyHook.cancel();
    pending.clear();
    windows.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** Reads who is on the standing decoy before Phantom Decoy handles the key and the decoy goes. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !ItemKinds.isAxe(player.inventory().mainHand())) {
      return;
    }
    EntityRef anchor = StealthKit.decoy(player);
    if (anchor != null) {
      pending.put(player.uuid(), new Pending(anchor.uuid(), onDecoy(anchor)));
    }
  }

  private List<MobRef> onDecoy(EntityRef anchor) {
    List<MobRef> mobs = new ArrayList<>();
    for (EntityRef entity : StealthCore.nearbyEntities(anchor.location(), getConfig().recordRadius,
        (EntityRef candidate) -> candidate instanceof MobRef)) {
      MobRef mob = (MobRef) entity;
      LivingRef hunted = mob.target();
      if (hunted != null && hunted.uuid().equals(anchor.uuid())) {
        mobs.add(mob);
      }
    }
    return mobs;
  }

  private void arrived(PlayerRef player, EntityRef anchor, Loc to) {
    Pending seen = pending.remove(player.uuid());
    if (getActiveLevel(player) <= 0 || !ItemKinds.isAxe(player.inventory().mainHand())) {
      return;
    }
    List<MobRef> mobs = seen != null && seen.anchor().equals(anchor.uuid()) ? seen.mobs() : onDecoy(anchor);
    if (!mobs.isEmpty()) {
      fire(player, null, to, false, new Switched(mobs));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Switched switched = context(Switched.class);
    PlayerRef player = use.player();
    if (switched == null || switched.mobs().isEmpty()) {
      return Outcome.MISSED;
    }
    List<MobRef> mobs = switched.mobs();
    List<MobRef> close = new ArrayList<>();
    int ticks = (int) Math.max(1L, getConfig().windowMillis / 50L);
    for (MobRef mob : mobs) {
      if (!mob.isDead() && withinReach(player, mob)) {
        close.add(mob);
        StealthUnseen.mark(mob, player, ticks);
      }
    }
    if (close.isEmpty()) {
      return Outcome.MISSED;
    }
    windows.put(player.uuid(), new Window(AdaptApi.clock().millis() + getConfig().windowMillis, close, use.level()));
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    addStat(player, "stealth.woodsmans-switch.switches", 1);
    return Outcome.QUIET;
  }

  private boolean withinReach(PlayerRef player, LivingRef mob) {
    double reach = getConfig().radius;
    return mob.location().position().subtract(player.location().position()).lengthSquared() <= reach * reach;
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e, ItemKinds::isAxe);
    if (combat == null) {
      return;
    }
    PlayerRef player = combat.attacker();
    Window window = windows.remove(player.uuid());
    if (window == null || e.isCancelled() || AdaptApi.clock().millis() > window.until()) {
      return;
    }
    turn(player, combat.target(), e.damage(), window);
  }

  private void turn(PlayerRef player, LivingRef struck, double hit, Window window) {
    double damage = hit * byLevel(getConfig().arcDamageByLevel, window.level());
    int count = 0;
    for (MobRef mob : window.mobs()) {
      if (mob.isDead() || !withinReach(player, mob) || !TargetRules.harmable(this, player, mob)
          || isProtectedFriendly(player, mob)) {
        continue;
      }
      boolean primary = mob.uuid().equals(struck.uuid());
      if (!primary) {
        AbilityDamage.deal(mob, damage, player);
      }
      shred(player, mob);
      count++;
    }
    if (count == 0) {
      return;
    }
    Loc center = player.location().add(0D, BODY_HEIGHT, 0D);
    cue(center, new FxCue(StealthDeclarations.cue("woodsmans_switch"),
            FxArgs.builder().number("radius", getConfig().radius).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.SWEEP_ATTACK, 3, getConfig().radius * 0.5D, 0D, getConfig().radius * 0.5D, 0.2D, 0D)
            .particle(Particles.SMOKE, 6, getConfig().radius * 0.5D, 0.1D, getConfig().radius * 0.5D, 0.1D, 0.01D)
            .chord(Sounds.ITEM_AXE_STRIP, 0.8F, 0.85F, Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.6F, 0.8F));
    addStat(player, "stealth.woodsmans-switch.creatures-cleaved", count);
  }

  /** Every Sunder stack on {@code target}, through Sundering Cleave when the player holds it and plain Sunder when not. */
  static void shred(PlayerRef player, LivingRef target) {
    int cap = AxesKit.sunderCap(player);
    if (cap > 0) {
      AxesKit.addSunder(player, target, cap);
      return;
    }
    AdaptApi.content().skill(SkillAxes.ID).ifPresent((Skill<?> axes) -> AxeSunder.shredFully(axes, player, target));
  }

  @ConfigDescription("After a Decoy Swap with an axe, your first swing is a full turn that hits every creature that was on the decoy.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the swing's damage each decoy attacker takes at levels 1, 2 and 3.", impact = "Higher values make the turn hit harder.")
    double[] arcDamageByLevel = {1D, 1.2D, 1.5D};
    @ConfigDoc(value = "Reach of the turn around you in blocks.", impact = "Higher values catch creatures standing farther away.")
    double radius = 4D;
    @ConfigDoc(value = "How far around the decoy creatures on it are noted when you swap, in blocks.", impact = "Higher values count creatures farther from the decoy.")
    double recordRadius = 16D;
    @ConfigDoc(value = "How long after arriving the swing counts, in milliseconds.", impact = "Higher values give more time to swing.")
    long windowMillis = 1_500L;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 5_000L};
    }
  }
}
