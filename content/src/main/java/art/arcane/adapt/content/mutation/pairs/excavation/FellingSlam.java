package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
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
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.adaptation.axe.AxeShieldSplitter;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.Slams;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Axes, third ability: Landshaper's slam started with the axe itself, or with a shovel while an axe
 * is on the hotbar, splits the ground like an axe blow. The line runs three blocks farther, every target takes the
 * axe's attack damage on top of the slam and Sundering Cleave stacks, and a raised shield goes down as an axe drops it.
 */
public final class FellingSlam extends PairAbility<FellingSlam.Config> {
  private static final String ROUTE = "excavation/felling_slam";
  private static final int HOTBAR = 9;
  private final ThreadLocal<Extension> extending = new ThreadLocal<>();
  private Subscription weapon = Subscription.NONE;
  private Subscription modifier = Subscription.NONE;
  private final Set<Long> waived = ConcurrentHashMap.newKeySet();

  /** The three blocks the slam runs on past Landshaper's own line, with the axe it lends and who the line already hit. */
  private record Extension(Lender lender, Set<UUID> hit) {
  }

  /** An axe lending its blow, in the main hand (slot -1) or a hotbar slot. */
  private record Lender(ItemRef axe, int slot) {
  }

  public FellingSlam(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
    requires(Landshaper.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().sunderStacksByLevel, level), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    weapon = Landshaper.weaponSlam(getId(), ItemKinds::isAxe, false);
    modifier = Slams.modifier(ROUTE, this::shape);
    Slams.route(ROUTE, this::slammed);
  }

  @Override
  public void unregister() {
    weapon.cancel();
    modifier.cancel();
    super.unregister();
  }

  /**
   * The axe that lends the slam its blow and where it sits: the one swung (slot -1, the main hand), else the best on
   * the hotbar behind a shovel; null for none.
   */
  private static @Nullable Lender lender(PlayerRef owner, @Nullable ItemRef held) {
    if (ItemKinds.isAxe(held)) {
      return new Lender(held, -1);
    }
    if (!ItemKinds.isShovel(held)) {
      return null;
    }
    Lender best = null;
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = owner.inventory().item(slot);
      if (ItemKinds.isAxe(item)
          && (best == null || AxeThrow.meleeBaseDamage(item.type()) > AxeThrow.meleeBaseDamage(best.axe().type()))) {
        best = new Lender(item, slot);
      }
    }
    return best;
  }

  /** Before each target is heaved: the axe's blow joins the slam's damage and a raised shield goes down. */
  private void shape(Slams.Pending pending, LivingRef target) {
    PlayerRef owner = pending.owner();
    if (getActiveLevel(owner) <= 0) {
      return;
    }
    Extension extension = extending.get();
    Lender lender = extension != null ? extension.lender() : lender(owner, pending.weapon());
    if (lender == null) {
      return;
    }
    if (extension != null && extension.hit().contains(target.uuid())) {
      pending.scaleDamage(0D);
      pending.cancelPush();
      return;
    }
    if (extension == null && lender.slot() < 0) {
      pending.waiveDurability();
      waived.add(pending.id());
    }
    pending.addDamage(AxeThrow.meleeBaseDamage(lender.axe().type()));
    AxeShieldSplitter.disable(owner, target, getConfig().shieldTicks);
  }

  /** After the heave: the slam runs on, its targets take Sunder stacks and the axe pays its wear. */
  private void slammed(Slams.Slam slam) {
    PlayerRef owner = slam.owner();
    if (getActiveLevel(owner) <= 0) {
      waived.remove(slam.id());
      return;
    }
    if (extending.get() != null) {
      shred(owner, slam, getActiveLevel(owner));
      return;
    }
    if (lender(owner, slam.weapon()) != null) {
      fire(owner, null, slam.origin(), false, slam);
    }
    waived.remove(slam.id());
  }

  @Override
  public Outcome run(BlockUse use) {
    Slams.Slam slam = context(Slams.Slam.class);
    PlayerRef owner = use.player();
    Landshaper landshaper = owned(Landshaper.ID, Landshaper.class);
    Lender lender = slam == null ? null : lender(owner, slam.weapon());
    if (slam == null || landshaper == null || lender == null) {
      return Outcome.MISSED;
    }
    int hits = shred(owner, slam, use.level());
    Set<UUID> hit = new HashSet<>();
    for (LivingRef target : slam.hit()) {
      hit.add(target.uuid());
    }
    Loc from = slam.origin().add(slam.direction().x() * slam.length(), 0D, slam.direction().z() * slam.length());
    extending.set(new Extension(lender, hit));
    try {
      landshaper.slamFrom(owner, from, slam.direction(), getConfig().lengthBonus, 1D, true);
    } finally {
      extending.remove();
    }
    if (lender.slot() >= 0 || waived.remove(slam.id())) {
      wear(owner, lender);
    }
    int length = slam.length() + getConfig().lengthBonus;
    ItemRef look = lender.axe().copyWithAmount(1);
    ExcavationFidelity.cue(this, slam.origin(), "felling_slam", FxArgs.builder().flag("hit", false)
            .vector("direction", slam.direction()).integer("length", length).integer("hits", hits).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx
            .particle(Particles.itemCrack(look), 6, slam.direction().x() * length, 0.1D, slam.direction().z() * length,
                0.4D, 0.05D)
            .sound(Sounds.ITEM_AXE_STRIP, 0.9F, 0.8F));
    HudStatus.cooldown(owner, this, landshaper.slamRemaining(owner.uuid()));
    return Outcome.QUIET;
  }

  /** Sunder stacks on every target the slam heaved, at the level's count; how many took them. */
  private int shred(PlayerRef owner, Slams.Slam slam, int level) {
    SunderingCleave cleave = owned(SunderingCleave.ID, SunderingCleave.class);
    int stacks = byLevel(getConfig().sunderStacksByLevel, level);
    int shredded = 0;
    int accents = 0;
    for (LivingRef target : slam.hit()) {
      if (target.isDead()) {
        continue;
      }
      if (cleave != null && cleave.shredAt(owner, target, stacks, cleave.getShredPerStack(1), stacks)) {
        shredded++;
      }
      if (accents++ < Signature.ACCENT_CAP) {
        ExcavationFidelity.cue(this, target, "felling_slam", FxArgs.builder().flag("hit", true)
                .vector("direction", slam.direction()).build(), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
            (FxEmitter fx) -> fx.sound(Sounds.ITEM_AXE_STRIP, 0.7F, 1F));
      }
    }
    return shredded;
  }

  /** Charges the lending axe its wear where it sits, never breaking it. */
  private void wear(PlayerRef owner, Lender lender) {
    int cost = getConfig().axeDurability;
    ItemRef axe = lender.slot() < 0 ? owner.inventory().mainHand() : owner.inventory().item(lender.slot());
    if (cost <= 0 || !ItemKinds.isAxe(axe) || axe.isUnbreakable() || axe.maxDamage() <= 0) {
      return;
    }
    axe.setDamage(Math.min(axe.maxDamage() - 1, axe.damage() + cost));
    if (lender.slot() < 0) {
      owner.inventory().setMainHand(axe);
    } else {
      owner.inventory().setItem(lender.slot(), axe);
    }
  }

  @ConfigDescription("Slam with an axe, or with a shovel while an axe is on the hotbar: the line runs farther, adds the axe's damage, shreds armor and drops shields.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks the slam line runs past Landshaper's own length.", impact = "Higher values reach farther into a crowd.")
    int lengthBonus = 3;
    @ConfigDoc(value = "Sundering Cleave stacks each target takes at levels 1, 2 and 3.", impact = "Higher values strip more armor.")
    int[] sunderStacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "Axe durability each slam costs.", impact = "Higher values wear the axe faster.")
    int axeDurability = 2;
    @ConfigDoc(value = "Ticks a raised shield the slam hits stays down, as an axe hit drops it.", impact = "Higher values leave shields down longer.")
    int shieldTicks = 30;
  }
}
