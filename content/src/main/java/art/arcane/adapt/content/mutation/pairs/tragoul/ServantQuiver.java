package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.tragoul.ServantRise;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TragOul leading Ranged, second ability: your servants draw arrows from your inventory, one for every two shots, and
 * those shots carry Arrow Piercing, then Pinning Shot, then Floaters as the level rises.
 */
public final class ServantQuiver extends PairAbility<ServantQuiver.Config> {
  private static final Id ARROW = Id.minecraft("arrow");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final int MAX_TRACKED = 512;

  private final Map<UUID, Integer> shots = new ConcurrentHashMap<>();
  private final Map<UUID, Integer> stamped = new ConcurrentHashMap<>();
  private final ServantWindows windows = new ServantWindows();

  public ServantQuiver(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Math.min(3, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    if (!(e.shooter() instanceof MobRef servant) || !(e.projectile() instanceof ProjectileRef arrow)) {
      return;
    }
    UUID ownerId = TragoulSkeletalServant.getServantOwnerId(servant);
    PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    int level = owner == null ? 0 : getActiveLevel(owner);
    if (level <= 0 || !draw(owner, servant)) {
      return;
    }
    Fx.attach(this, arrow, new FxCue(TragOulDeclarations.CUE_OWNER_TRAIL,
        FxArgs.builder().color("tint", ServantRise.ownerTint(owner.uuid())).build()), FxKind.AESTHETIC, owner);
    if (windows.isOpen(owner)) {
      stamp(arrow, level);
    } else {
      fire(owner, null, servant.location(), false, arrow);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef arrow = context(ProjectileRef.class);
    if (arrow == null) {
      return Outcome.MISSED;
    }
    stamp(arrow, use.level());
    windows.open(use.player(), getConfig().windowTicks);
    return Outcome.lasting(use.player(), getConfig().windowTicks);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    Integer level = stamped.remove(e.projectile().uuid());
    if (level == null || !(e.hitEntity() instanceof LivingRef victim) || victim.isDead()) {
      return;
    }
    if (level >= 2) {
      victim.addEffect(EffectInstance.of(SLOWNESS, getConfig().pinTicks, getConfig().pinAmplifier));
    }
    if (level >= 3) {
      victim.addEffect(EffectInstance.of(LEVITATION, getConfig().floatTicks, 0));
    }
  }

  /** Every second shot of a servant spends one of the owner's arrows; false when it could not be paid. */
  private boolean draw(PlayerRef owner, MobRef servant) {
    int count = shots.merge(servant.uuid(), 1, Integer::sum);
    if (shots.size() > MAX_TRACKED) {
      shots.clear();
    }
    if (count % 2 == 0) {
      return true;
    }
    ItemRef arrow = AdaptApi.platform().host().items().create(ARROW);
    if (!owner.inventory().containsAtLeast(arrow, 1)) {
      shots.remove(servant.uuid());
      return false;
    }
    owner.inventory().removeSimilar(arrow, 1);
    return true;
  }

  private void stamp(ProjectileRef arrow, int level) {
    arrow.setPierceLevel(Math.max(arrow.pierceLevel(), getConfig().pierceLevel));
    if (stamped.size() >= MAX_TRACKED) {
      stamped.clear();
    }
    stamped.put(arrow.uuid(), level);
  }

  @ConfigDescription("Servants shoot your arrows, one per two shots, with Arrow Piercing, Pinning Shot and Floaters by level.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Pierce level the servants' shots carry.", impact = "Higher values pass through more mobs.")
    int pierceLevel = 1;
    @ConfigDoc(value = "Ticks of Slowness a pinning shot leaves, from level 2.", impact = "Higher values hold mobs in place longer.")
    int pinTicks = 40;
    @ConfigDoc(value = "Slowness amplifier of a pinning shot.", impact = "Higher values slow mobs more.")
    int pinAmplifier = 2;
    @ConfigDoc(value = "Ticks of Levitation a floating shot leaves, at level 3.", impact = "Higher values lift mobs longer.")
    int floatTicks = 20;
    @ConfigDoc(value = "Ticks the ability stays active after it fires before its cue may play again.", impact = "Higher values play the cue less often.")
    int windowTicks = 100;
  }
}
