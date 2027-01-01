package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCurseCleansing;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingGrindstones;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Enchanting leading Hunter, third ability: each focused hit you land in a row on a mob in enchanted gear raises the
 * chance its death siphons one of those enchantments into a book.
 */
public final class SiphonFocus extends PairAbility<SiphonFocus.Config> {
  private static final Id BONE = Id.minecraft("bone");
  /** Most notches one focus shows; later stacks still raise the chance. */
  static final int MAX_NOTCHES = 5;
  /** How long one hit's notches stay. */
  static final long NOTCH_TICKS = 12L;
  private static final double BOOK_RISE = 0.4D;
  private static final int BOOK_TICKS = 8;
  private static final EquipmentSlot[] GEAR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET, EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND};

  private final Map<UUID, Focus> focus = new ConcurrentHashMap<>();
  private final Map<UUID, FxAttach> notches = new ConcurrentHashMap<>();

  public SiphonFocus(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spyglass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chancePerStackByLevel, level), 0), 1);
    statLore(v, Format.pc(getConfig().maximumChance, 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim) || victim instanceof PlayerRef
        || getActiveLevel(player) <= 0 || enchantments(victim).isEmpty()) {
      return;
    }
    long now = System.currentTimeMillis();
    Focus last = focus.get(player.uuid());
    int stacks = last != null && last.target().equals(victim.uuid()) && now - last.at() <= getConfig().decayMillis ? last.stacks() + 1 : 1;
    focus.put(player.uuid(), new Focus(victim.uuid(), stacks, now));
    notch(player, victim, stacks);
  }

  /**
   * The attacker's own mark of the focus: a notch per stack at the hit, drawn by their client alone and ended at the
   * next hit or after {@link #NOTCH_TICKS}. Clients without cues get the same count of dust, sent to the attacker only.
   */
  private void notch(PlayerRef player, LivingRef victim, int stacks) {
    Vec3 hit = EnchantingPairKit.contact(player, victim);
    FxAttach previous = notches.remove(player.uuid());
    if (previous != null) {
      previous.end();
    }
    FxAttach attach = Fx.attachOwn(this, player, new FxCue(EnchantingDeclarations.CUE_SIPHON_NOTCH, FxArgs.builder()
        .entity("victim", victim.uuid()).integer("stacks", stacks).vector("hit", hit).build()), FxKind.AESTHETIC);
    if (!attach.active()) {
      fx(victim.location().add(hit.x(), hit.y(), hit.z()), FxPriority.COMBAT, FxKind.AESTHETIC, player).only(player)
          .particle(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.6F), Math.min(stacks, MAX_NOTCHES), 0, 0, 0, 0.05D, 0D);
      return;
    }
    notches.put(player.uuid(), attach);
    AdaptApi.scheduler().runEntity(player, () -> {
      if (notches.remove(player.uuid(), attach)) {
        attach.end();
      }
    }, NOTCH_TICKS);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    Focus held = killer == null ? null : focus.get(killer.uuid());
    if (e.platformCancelled() || held == null || !held.target().equals(e.entity().uuid()) || getActiveLevel(killer) <= 0) {
      return;
    }
    fire(killer, null, e.entity().location(), Mutations.farmed(killer, e.entity()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    Focus held = focus.remove(use.player().uuid());
    if (e == null || held == null) {
      return Outcome.MISSED;
    }
    double chance = Math.min(getConfig().maximumChance, held.stacks() * byLevel(getConfig().chancePerStackByLevel, use.level()));
    List<Map.Entry<Id, Integer>> enchants = enchantments(e.entity());
    if (enchants.isEmpty() || ThreadLocalRandom.current().nextDouble() >= chance) {
      return Outcome.MISSED;
    }
    Map.Entry<Id, Integer> picked = enchants.get(ThreadLocalRandom.current().nextInt(enchants.size()));
    ItemRef book = EnchantingGrindstones.book(picked.getKey(), picked.getValue());
    if (book == null) {
      return Outcome.MISSED;
    }
    e.drops().add(book);
    Loc chest = e.entity().location().add(0D, e.entity().height() * 0.6D, 0D);
    ItemRef bone = AdaptApi.platform().host().items().create(BONE, 1);
    EnchantingCues.play(this, chest, EnchantingDeclarations.CUE_SIPHON_BOOK, FxArgs.EMPTY, FxPriority.COMBAT, use.player(),
        (FxEmitter fx) -> {
          rising(chest, book, use.player());
          fx.particle(Particles.itemCrack(bone), 3, 0, 0, 0, 0.15D, 0.05D);
        });
    EnchantingPairKit.packRise(this, chest, use.player(), PackLook.GLYPH, SkillMaterial.ENCHANTING_INK, new Vec3(0.3D, 0.3D, 0.3D),
        BOOK_RISE, BOOK_TICKS);
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    focus.remove(e.player().uuid());
    FxAttach notch = notches.remove(e.player().uuid());
    if (notch != null) {
      notch.end();
    }
  }

  /** The plain siphon: the enchanted book itself rising {@link #BOOK_RISE} off the corpse, seen only without cues. */
  private void rising(Loc chest, ItemRef book, PlayerRef player) {
    DisplayRig rig = DisplayRig.open(this, chest, 16D, BOOK_TICKS + 2, FxKind.AESTHETIC, player, PackLook::plainViewer);
    if (rig == null) {
      return;
    }
    ItemDisplayRef part = rig.item(book, bookPose(0D), Billboard.VERTICAL, null);
    if (part == null) {
      rig.close();
      return;
    }
    rig.reveal();
    rig.later(1, () -> rig.pose(part, bookPose(BOOK_RISE), BOOK_TICKS - 1));
    rig.later(BOOK_TICKS, rig::close);
  }

  private static Transform bookPose(double rise) {
    return new Transform(new Vec3(0D, rise, 0D), Quat.IDENTITY, new Vec3(0.35D, 0.35D, 0.35D), Quat.IDENTITY);
  }

  private static List<Map.Entry<Id, Integer>> enchantments(LivingRef mob) {
    List<Map.Entry<Id, Integer>> found = new ArrayList<>();
    for (EquipmentSlot slot : GEAR) {
      ItemRef worn = mob.equipment(slot);
      if (worn == null || worn.isEmpty()) {
        continue;
      }
      for (Map.Entry<Id, Integer> enchant : worn.enchantments().entrySet()) {
        if (!EnchantingCurseCleansing.isCurse(enchant.getKey())) {
          found.add(Map.entry(enchant.getKey(), enchant.getValue()));
        }
      }
    }
    return found;
  }

  private record Focus(UUID target, int stacks, long at) {
  }

  @ConfigDescription("Focused hits in a row on a mob in enchanted gear raise the chance its death drops a siphoned book.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Book chance each focused hit adds at levels 1, 2 and 3.", impact = "Higher values siphon books sooner.")
    double[] chancePerStackByLevel = {0.12D, 0.2D, 0.25D};
    @ConfigDoc(value = "Highest book chance focus can reach.", impact = "Higher values allow surer siphons.")
    double maximumChance = 1D;
    @ConfigDoc(value = "Milliseconds between hits before the focus is lost.", impact = "Higher values forgive slower hits.")
    long decayMillis = 4_000L;
  }
}
