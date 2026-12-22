package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Enchanting leading Brewing, second ability: a potion clicked onto a weapon coats it with the potion's harmful effects,
 * given on each hit for a budget of hits, or onto an armor piece with its helpful effects, which run while the piece is
 * worn. Unbreaking stretches both budgets; one armor coating runs at a time and instant effects never coat.
 */
public final class CoatedSteel extends PairAbility<CoatedSteel.Config> {
  private static final Id POTION = Id.minecraft("potion");
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");
  private static final Id UNBREAKING = Id.minecraft("unbreaking");
  private static final Id BOTTLE_EMPTY = Id.minecraft("item.bottle.empty");
  private static final Id SPLASH_BREAK = Id.minecraft("entity.splash_potion.break");
  private static final DataKey<String> COAT = DataKey.adapt("enchanting-coated-steel", DataCodecs.STRING);
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
  private static final int KIND_COAT = 0;
  private static final int KIND_HIT = 1;
  private static final int KIND_WORN = 2;
  private final Map<UUID, Long> running = playerState();

  public CoatedSteel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
    setInterval(getConfig().pulseMillis);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().secondsPerHitByLevel, level) * 1000D, 0), 1);
    statLore(v, byLevel(getConfig().hitsByLevel, level), 2);
    statLore(v, Format.pc(byLevel(getConfig().wornFactorByLevel, level), 0), 3);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryClickEvent e) {
    if (e.action() != InventoryAction.SWAP_WITH_CURSOR || e.click() != ClickKind.LEFT
        || (e.slotKind() != SlotKind.CONTAINER && e.slotKind() != SlotKind.ARMOR && e.slotKind() != SlotKind.QUICKBAR)
        || !isPotion(e.cursor()) || (!weapon(e.currentItem()) && !armor(e.currentItem())) || getActiveLevel(e.player()) <= 0) {
      return;
    }
    e.setCancelled(true);
    fire(e.player(), null, FxAnchors.hand(e.player(), Hand.MAIN_HAND), false, e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.dealing()) {
      return;
    }
    Coat coat = Coat.read(player.inventory().mainHand());
    if (coat == null || coat.armor() || !player.uuid().equals(coat.owner()) || getActiveLevel(player) <= 0
        || !TargetRules.harmable(this, player, target)) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    InventoryClickEvent click = context(InventoryClickEvent.class);
    if (click != null) {
      return coat(use, click);
    }
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    return hit != null && hit.entity() instanceof LivingRef target ? strike(use, target) : Outcome.MISSED;
  }

  private Outcome coat(BlockUse use, InventoryClickEvent click) {
    PlayerRef player = use.player();
    ItemRef item = click.currentItem().copy();
    ItemRef potion = click.cursor();
    boolean armor = armor(item);
    int unbreaking = item.enchantmentLevel(UNBREAKING);
    List<Dose> doses = new ArrayList<>();
    for (EffectInstance effect : Brews.effects(potion)) {
      if (Brews.instant(effect.type()) || effect.isInfinite() || effect.durationTicks() <= 0
          || (armor ? !Brews.beneficial(effect.type()) : !Brews.harmful(effect.type()))) {
        continue;
      }
      int ticks = armor ? (int) Math.round(effect.durationTicks() * byLevel(getConfig().wornFactorByLevel, use.level())
          * (1D + getConfig().wornPerUnbreaking * unbreaking)) : 0;
      doses.add(new Dose(effect.type(), effect.amplifier(), ticks));
    }
    if (doses.isEmpty()) {
      HudStatus.show(player, this, text("refused"));
      return Outcome.MISSED;
    }
    long budget = armor ? System.currentTimeMillis()
        : Math.round(byLevel(getConfig().hitsByLevel, use.level()) * (1D + getConfig().hitsPerUnbreaking * unbreaking));
    new Coat(armor, player.uuid(), budget, doses).write(item);
    click.setCurrentItem(item);
    click.setCursor(POTION.equals(potion.type())
        ? AdaptApi.platform().host().items().create(GLASS_BOTTLE, 1) : AdaptApi.platform().host().items().empty());
    cue(player, FxAnchors.hand(player, Hand.MAIN_HAND), KIND_COAT, doses, player);
    return Outcome.QUIET;
  }

  private Outcome strike(BlockUse use, LivingRef target) {
    PlayerRef player = use.player();
    ItemRef weapon = player.inventory().mainHand().copy();
    Coat coat = Coat.read(weapon);
    if (coat == null || coat.armor()) {
      return Outcome.MISSED;
    }
    double share = target instanceof PlayerRef ? getConfig().playerShare : 1D;
    int ticks = (int) Math.round(byLevel(getConfig().secondsPerHitByLevel, use.level()) * 20D * share);
    for (Dose dose : coat.doses()) {
      target.addEffect(EffectInstance.of(dose.effect(), ticks, dose.amplifier()).withParticles(true));
    }
    long left = coat.budget() - 1L;
    if (left <= 0L) {
      weapon.data().remove(COAT);
    } else {
      new Coat(false, coat.owner(), left, coat.doses()).write(weapon);
    }
    player.inventory().setMainHand(weapon);
    cue(player, FxAnchors.contact(target, player.location()), KIND_HIT, coat.doses(), player);
    return Outcome.QUIET;
  }

  @Override
  public void onTick() {
    for (PlayerProfile profile : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = profile.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> {
          if (player.isOnline() && getActiveLevel(player) > 0) {
            wear(player);
          }
        });
      }
    }
  }

  /** Runs the newest armor coating the player wears for one pulse and spends that much of it. */
  private void wear(PlayerRef player) {
    EquipmentSlot newest = null;
    Coat coat = null;
    for (EquipmentSlot slot : ARMOR) {
      Coat worn = Coat.read(player.equipment(slot));
      if (worn != null && worn.armor() && player.uuid().equals(worn.owner()) && (coat == null || worn.budget() > coat.budget())) {
        newest = slot;
        coat = worn;
      }
    }
    if (coat == null) {
      running.remove(player.uuid());
      return;
    }
    int pulse = (int) (getConfig().pulseMillis / 50L);
    List<Dose> left = new ArrayList<>();
    for (Dose dose : coat.doses()) {
      player.addEffect(EffectInstance.of(dose.effect(), pulse + getConfig().overlapTicks, dose.amplifier()).withAmbient(true));
      if (dose.ticks() > pulse) {
        left.add(new Dose(dose.effect(), dose.amplifier(), dose.ticks() - pulse));
      }
    }
    ItemRef piece = player.equipment(newest).copy();
    if (left.isEmpty()) {
      piece.data().remove(COAT);
    } else {
      new Coat(true, coat.owner(), coat.budget(), left).write(piece);
    }
    player.setEquipment(newest, piece);
    Long before = running.put(player.uuid(), coat.budget());
    if (before == null || before != coat.budget()) {
      cue(player, player.location().add(0D, FxAnchors.HAND_HEIGHT, 0D), KIND_WORN, coat.doses(), player);
    }
  }

  private void cue(PlayerRef player, Loc at, int kind, List<Dose> doses, PlayerRef cause) {
    Id effect = doses.getFirst().effect();
    EnchantingCues.play(this, at, EnchantingDeclarations.CUE_COATED_STEEL,
        FxArgs.builder().integer("kind", kind).color("color", Potions.color(effect)).build(), FxPriority.COMBAT, cause,
        (FxEmitter fx) -> {
          fx.dustBurst(Potions.color(effect), kind == KIND_WORN ? 6 : 4, 0.2D, 0.7F);
          if (kind == KIND_COAT) {
            fx.particle(Particles.ENCHANT, 6, 0D, 0.2D, 0D, 0.2D, 0.2D).sound(BOTTLE_EMPTY, 0.7F, 1.1F);
          } else if (kind == KIND_HIT) {
            fx.sound(SPLASH_BREAK, 0.25F, 1.6F);
          }
        });
  }

  private static boolean isPotion(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && item.potionContents().isPresent();
  }

  private static boolean weapon(@Nullable ItemRef item) {
    return item != null && (ItemKinds.isSword(item) || ItemKinds.isAxe(item) || ItemKinds.isTrident(item)
        || ItemKinds.isMace(item) || ItemKinds.isSpear(item));
  }

  private static boolean armor(@Nullable ItemRef item) {
    return item != null && (ItemKinds.isHelmet(item) || ItemKinds.isChestplate(item) || ItemKinds.isLeggings(item)
        || ItemKinds.isBoots(item));
  }

  /** One effect of a coating, at its brewed amplifier; armor doses keep the ticks they have left to run. */
  private record Dose(Id effect, int amplifier, int ticks) {
  }

  /**
   * A coating: weapon or armor, the player it works for, a budget (hits left on a weapon, the coating time in epoch
   * millis on armor, so the newest worn piece runs) and its doses.
   */
  private record Coat(boolean armor, UUID owner, long budget, List<Dose> doses) {
    void write(ItemRef item) {
      StringBuilder raw = new StringBuilder(armor ? "A" : "W").append('|').append(owner).append('|').append(budget).append('|');
      for (int index = 0; index < doses.size(); index++) {
        Dose dose = doses.get(index);
        raw.append(index == 0 ? "" : ";").append(dose.effect()).append(',').append(dose.amplifier()).append(',').append(dose.ticks());
      }
      item.data().set(COAT, raw.toString());
    }

    static @Nullable Coat read(@Nullable ItemRef item) {
      String raw = item == null || item.isEmpty() ? null : item.data().get(COAT);
      String[] parts = raw == null ? new String[0] : raw.split("\\|", -1);
      if (parts.length != 4 || parts[3].isEmpty()) {
        return null;
      }
      try {
        List<Dose> doses = new ArrayList<>();
        for (String part : parts[3].split(";")) {
          String[] dose = part.split(",", -1);
          doses.add(new Dose(Id.parse(dose[0]), Integer.parseInt(dose[1]), Integer.parseInt(dose[2])));
        }
        return new Coat(parts[0].equals("A"), UUID.fromString(parts[1]), Long.parseLong(parts[2]), doses);
      } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException ignored) {
        return null;
      }
    }
  }

  @ConfigDescription("Coat a weapon with a harmful potion to give its effects on every hit, or armor with a helpful one to keep its effects running while worn.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Seconds a coated weapon's effects last on each hit at levels 1, 2 and 3.", impact = "Higher values keep hit effects on longer.")
    double[] secondsPerHitByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Hits a weapon coating lasts at levels 1, 2 and 3, before Unbreaking.", impact = "Higher values make weapon coatings last longer.")
    int[] hitsByLevel = {40, 80, 150};
    @ConfigDoc(value = "Extra share of hits for each Unbreaking level on the weapon.", impact = "Higher values reward Unbreaking weapons.")
    double hitsPerUnbreaking = 0.5D;
    @ConfigDoc(value = "Multiplier on the potion's duration for an armor coating at levels 1, 2 and 3.", impact = "Higher values keep armor coatings running longer.")
    double[] wornFactorByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Extra share of worn time for each Unbreaking level on the armor piece.", impact = "Higher values reward Unbreaking armor.")
    double wornPerUnbreaking = 0.25D;
    @ConfigDoc(value = "Share of the per-hit duration a player target gets.", impact = "Higher values make coatings harsher in PvP.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Milliseconds between armor coating pulses.", impact = "Lower values spend armor coatings in finer steps.")
    long pulseMillis = 1_000L;
    @ConfigDoc(value = "Extra ticks each armor pulse's effect lasts past the next pulse, so it never blinks off.", impact = "Higher values leave the effect on longer after the piece comes off.")
    int overlapTicks = 40;
  }
}
