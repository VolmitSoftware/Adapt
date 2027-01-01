package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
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
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.axe.AxeShards;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.ExperiencePoints;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Axes leading Enchanting, first ability: every axe hit and Worldsplitter throw hit burns a few experience points for
 * bonus damage that grows with every enchantment level on the axe. Mobs take it as magic, players as plain damage.
 */
public final class ArcaneEdge extends PairAbility<ArcaneEdge.Config> {
  private static final String LANG = "mutated.signature.axes.enchanting.first.";
  private static final Id MAGIC = Id.minecraft("magic");
  private static final Vec3 GLYPH_SIZE = new Vec3(0.12D, 0.12D, 0.02D);
  /** Experience levels the player keeps: Arcane Edge and Spellbark spend nothing that would take them below it. */
  public static final PlayerPreference<Reserve> RESERVE = PlayerPreference.of("reserve", Reserve.class, Reserve.THIRTY,
      List.of(new PlayerPreference.Choice<>(Reserve.NONE, Text.key(LANG + "reserve_0"), Id.minecraft("glass_bottle"), 1),
          new PlayerPreference.Choice<>(Reserve.TEN, Text.key(LANG + "reserve_10"), Id.minecraft("experience_bottle"), 1),
          new PlayerPreference.Choice<>(Reserve.TWENTY, Text.key(LANG + "reserve_20"), Id.minecraft("experience_bottle"), 1),
          new PlayerPreference.Choice<>(Reserve.THIRTY, Text.key(LANG + "reserve_30"), Id.minecraft("experience_bottle"), 1),
          new PlayerPreference.Choice<>(Reserve.FIFTY, Text.key(LANG + "reserve_50"), Id.minecraft("enchanting_table"), 1)))
      .labelled(Text.key(LANG + "reserve"));

  /** The axe each player last threw, read when its throw lands. */
  private final Map<UUID, ItemRef> thrown = playerState();
  /** A mob-hit bonus waiting for the same swing's Sundering Cleave arc to carry its share. */
  private final Map<UUID, Carry> carried = playerState();

  public ArcaneEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
    AxesKit.onCleave(this, this::cleaved);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, RESERVE);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(perLevel(level), 1), 1);
    statLore(v, getConfig().pointsPerHit, 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    AxesKit.Launched ball = AxesKit.justThrown(e.player());
    if (ball != null && ball.item() != null && !ball.item().isEmpty() && getActiveLevel(e.player()) > 0) {
      thrown.put(e.player().uuid(), ball.item().copy());
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || target.uuid().equals(player.uuid()) || getActiveLevel(player) <= 0) {
      return;
    }
    Worldsplitter splitter = owned(Worldsplitter.ID, Worldsplitter.class);
    ItemRef weapon;
    boolean melee;
    if (splitter != null && splitter.throwing.isThrowDamage(e)) {
      ItemRef flew = thrown.get(player.uuid());
      weapon = flew != null ? flew : player.inventory().mainHand();
      melee = false;
    } else if (!AbilityDamage.dealing() && !AbilityDamage.fixed(e) && e.cause() == DamageCause.ENTITY_ATTACK
        && AxesKit.countsAsAxe(player, player.inventory().mainHand())) {
      weapon = player.inventory().mainHand();
      melee = true;
    } else {
      return;
    }
    if (!eligible(player, target)) {
      return;
    }
    fire(player, target, target.location(), false, new Hit(e, target, weapon, melee));
  }

  @Override
  public Outcome run(BlockUse use) {
    Hit hit = context(Hit.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int levels = countedLevels(hit.weapon(), getConfig().maxCountedLevels);
    double bonus = levels * perLevel(use.level());
    if (bonus <= 0D || !spend(player, getConfig().pointsPerHit, reserveLevels(this, player))) {
      return Outcome.MISSED;
    }
    LivingRef target = hit.target();
    if (target instanceof PlayerRef) {
      hit.event().setDamage(hit.event().damage() + bonus);
    } else {
      AdaptApi.scheduler().runEntity(target, () -> AbilityDamage.dealAs(target, bonus, MAGIC, player));
      if (hit.melee()) {
        carried.put(player.uuid(), new Carry(AdaptApi.clock().tick(), bonus));
      }
    }
    addStat(player, "axes.arcane-edge.bonus", (int) Math.round(bonus));
    show(player, target, levels);
    return Outcome.QUIET;
  }

  /** The arc of a mob hit carries its share of the bonus; a player hit's bonus is already in the swing's damage. */
  private void cleaved(PlayerRef player, SunderingCleave.Cleave cleave) {
    Carry carry = carried.remove(player.uuid());
    if (carry == null || carry.tick() != AdaptApi.clock().tick() || cleave.hit().isCancelled()) {
      return;
    }
    double share = carry.bonus() * AxesKit.cleaveShare(player);
    if (share <= 0D) {
      return;
    }
    for (LivingRef struck : cleave.arcTargets()) {
      if (!eligible(player, struck)) {
        continue;
      }
      AdaptApi.scheduler().runEntity(struck, () -> {
        if (struck instanceof PlayerRef) {
          AbilityDamage.deal(struck, share, player);
        } else {
          AbilityDamage.dealAs(struck, share, MAGIC, player);
        }
      });
    }
  }

  private boolean eligible(PlayerRef player, LivingRef target) {
    return !target.isDead() && !target.has(EntityTrait.ARMOR_STAND) && !Mutations.farmed(player, target)
        && TargetRules.harmable(this, player, target);
  }

  /** Glyphs peel off the axe edge at the contact in enchanter's ink over a steel glint; a page turns high. */
  private void show(PlayerRef player, LivingRef target, int levels) {
    Loc at = FxAnchors.contact(target, player.location());
    Vec3 away = at.position().subtract(player.location().position());
    AxeShards.pack(this, player, at, away, PackLook.GLYPH, SkillMaterial.ENCHANTING_INK, 2, GLYPH_SIZE, 0.4D, -0.3D, 3, 6);
    cue(at, new FxCue(AxesDeclarations.CUE_ARCANE_EDGE, FxArgs.builder().integer("levels", levels).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 6, 0D, 0.2D, 0D, 0.25D, 0.4D)
            .particle(Particles.dust(SkillMaterial.ENCHANTING_INK, 0.5F), 3, 0D, 0D, 0D, 0.15D, 0D)
            .particle(Particles.dust(SkillMaterial.AXES_STEEL, 0.5F), 2, 0D, 0D, 0D, 0.1D, 0D)
            .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.5F, 1.7F));
  }

  /**
   * Enchantment levels on {@code weapon} that count: every enchantment but curses, each clamped to its vanilla maximum,
   * the total held at {@code cap}.
   */
  static int countedLevels(ItemRef weapon, int cap) {
    if (weapon == null || weapon.isEmpty()) {
      return 0;
    }
    int total = 0;
    for (Map.Entry<Id, Integer> enchantment : weapon.enchantments().entrySet()) {
      if (enchantment.getKey().path().endsWith("_curse")) {
        continue;
      }
      int max = AdaptApi.platform().host().registries().enchantmentMaxLevel(enchantment.getKey());
      int level = Math.max(0, enchantment.getValue());
      total += max > 0 ? Math.min(level, max) : level;
    }
    return Math.min(Math.max(0, cap), total);
  }

  /**
   * Takes {@code points} from the player when that leaves at least {@code reserveLevels} levels' worth of experience;
   * false and nothing taken otherwise.
   */
  static boolean spend(PlayerRef player, int points, int reserveLevels) {
    if (points <= 0) {
      return true;
    }
    int held = ExperiencePoints.pointsAt(Math.max(0, player.level()))
        + Math.round(Math.max(0F, Math.min(1F, player.expProgress())) * ExperiencePoints.pointsToNext(Math.max(0, player.level())));
    if (held - points < ExperiencePoints.pointsAt(Math.max(0, reserveLevels))) {
      return false;
    }
    return ExperiencePoints.take(player, points) == points;
  }

  /** The level reserve the player chose on Arcane Edge, which Spellbark shares; the default when it is not found. */
  static int reserveLevels(PairAbility<?> reader, PlayerRef player) {
    MutationSlot first = new MutationSlot(reader.getSlot().pair(), AbilitySlot.FIRST);
    Adaptation<?> ability = AdaptApi.content().adaptation(first.pair().child(first.adaptationKey())).orElse(null);
    return (ability == null ? RESERVE.defaultValue() : ability.preference(player, RESERVE)).levels;
  }

  double perLevel(int level) {
    return Math.max(0D, byLevel(getConfig().perLevelByLevel, level));
  }

  @Override
  public void unregister() {
    thrown.clear();
    carried.clear();
    super.unregister();
  }

  /** Experience levels kept back from Arcane Edge and Spellbark. */
  public enum Reserve {
    NONE(0), TEN(10), TWENTY(20), THIRTY(30), FIFTY(50);

    final int levels;

    Reserve(int levels) {
      this.levels = levels;
    }
  }

  private record Hit(EntityDamageByEntityEvent event, LivingRef target, ItemRef weapon, boolean melee) {
  }

  private record Carry(long tick, double bonus) {
  }

  @ConfigDescription("Each axe hit burns a little experience for bonus damage that grows with every enchantment level on the axe.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bonus damage per counted enchantment level at levels 1, 2 and 3.", impact = "Higher values make every hit with an enchanted axe hit harder.")
    double[] perLevelByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Experience points each boosted hit spends.", impact = "Higher values drain the bar faster.")
    int pointsPerHit = 3;
    @ConfigDoc(value = "Most enchantment levels counted on one axe.", impact = "Higher values let heavily enchanted axes hit harder.")
    int maxCountedLevels = 20;
  }
}
