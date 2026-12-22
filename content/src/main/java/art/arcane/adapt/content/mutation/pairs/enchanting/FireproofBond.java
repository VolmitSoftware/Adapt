package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BuoyancyPort;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingSoulVault;
import art.arcane.adapt.content.adaptation.enchanting.SoulDropsEvent;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.Environment;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Enchanting leading Nether, second ability: when you die in the Nether or to fire, your most enchanted drops that
 * Soul Link does not already save never burn and float on lava.
 */
public final class FireproofBond extends PairAbility<FireproofBond.Config> {
  private static final Id LAVA = Id.minecraft("lava");
  private static final Set<DamageCause> FIERY = Set.of(DamageCause.LAVA, DamageCause.FIRE, DamageCause.FIRE_TICK,
      DamageCause.HOT_FLOOR);
  private static final DataKey<Byte> FIREPROOF = DataKey.adapt("enchanting-fireproof-bond", DataCodecs.BYTE);

  public FireproofBond(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().itemsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(SoulDropsEvent dropsEvent) {
    PlayerDeathEvent e = dropsEvent.death();
    PlayerRef player = e.player();
    if (e.keepInventory() || getActiveDeathLevel(player) <= 0
        || (player.world().environment() != Environment.NETHER && !FIERY.contains(e.cause()))
        || candidates(e.drops()).isEmpty()) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerDeathEvent e = context(PlayerDeathEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    List<ItemRef> drops = e.drops();
    List<Integer> candidates = candidates(drops);
    if (candidates.isEmpty()) {
      return Outcome.MISSED;
    }
    candidates.sort(Comparator.comparingInt((Integer index) -> enchantLevels(drops.get(index))).reversed());
    int covered = Math.min(candidates.size(), byLevel(getConfig().itemsByLevel, use.level()));
    for (int i = 0; i < covered; i++) {
      int index = candidates.get(i);
      ItemRef tagged = drops.get(index).copy();
      tagged.data().set(FIREPROOF, (byte) 1);
      drops.set(index, tagged);
    }
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ItemSpawnEvent e) {
    ItemEntityRef drop = e.item();
    ItemRef item = drop.item();
    if (item == null || !item.data().has(FIREPROOF)) {
      return;
    }
    // The tag only marks the drop; stripping it lets the item stack with its kind again once picked up.
    ItemRef plain = item.copy();
    plain.data().remove(FIREPROOF);
    drop.setItem(plain);
    drop.setInvulnerable(true);
    drop.setFireTicks(0);
    BuoyancyPort floats = BuoyancyPort.current();
    if (floats.available()) {
      floats.buoyant(drop, LAVA, 0);
    }
    // No timer: the bridge ends an attachment once its entity is gone, so the seal lasts as long as the protection.
    FxAttach seal = Fx.attach(this, drop, new FxCue(EnchantingDeclarations.CUE_FIREPROOF_BOND, FxArgs.builder()
        .color("tint", SkillMaterial.ENCHANTING_INK).flag("floats", floats.available()).build()), FxKind.FUNCTIONAL, null);
    EnchantingPairKit.packMark(this, e.location().add(0D, 0.25D, 0D), null, PackLook.SOUL_HOOP, null, new Vec3(0.5D, 0.5D, 0.5D),
        Quat.IDENTITY, 8);
    if (!seal.active()) {
      fx(e.location().add(0D, 0.25D, 0D), FxPriority.AMBIENT, FxKind.FUNCTIONAL, null)
          .particle(Particles.ENCHANT, 6, 0, 0, 0, 0.3D, 0.05D)
          .particle(Particles.SOUL_FIRE_FLAME, 2, 0, 0, 0, 0.15D, 0.01D);
    }
  }

  /** Indexes of the enchanted drops Soul Link and Soulforged do not already pull out of the death. */
  private static List<Integer> candidates(List<ItemRef> drops) {
    List<Integer> found = new ArrayList<>();
    for (int index = 0; index < drops.size(); index++) {
      ItemRef item = drops.get(index);
      if (ItemKinds.isItem(item) && !EnchantingSoulVault.linked(item) && enchantLevels(item) > 0) {
        found.add(index);
      }
    }
    return found;
  }

  private static int enchantLevels(ItemRef item) {
    int levels = 0;
    for (int level : item.enchantments().values()) {
      levels += level;
    }
    for (int level : item.storedEnchantments().values()) {
      levels += level;
    }
    return levels;
  }

  @ConfigDescription("When you die in the Nether or to fire, your most enchanted drops never burn and float on lava.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Drops protected per qualifying death at levels 1, 2 and 3.", impact = "Higher values protect more items.")
    int[] itemsByLevel = {2, 4, 6};
  }
}
