package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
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
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;

/**
 * Architect leading Golemancy, third ability: right-click one of your golems with building blocks and they bolt on as
 * plates. Each plate adds armor from its block's hardness, four plates stop knockback, obsidian or blackstone plates
 * stop fire, and a heavy hit knocks one plate off to drop as its block. Plates are kept by golem id in the owner's
 * file, so they survive Stasis.
 */
public final class MasonryPlating extends PairAbility<MasonryPlating.Config> {
  private static final Id ARMOR_KEY = Id.adapt("mut/architect-golemancy/masonry-plating/armor");
  private static final Id KNOCKBACK_KEY = Id.adapt("mut/architect-golemancy/masonry-plating/knockback");
  private static final Set<DamageCause> FIRE = EnumSet.of(DamageCause.FIRE, DamageCause.FIRE_TICK, DamageCause.LAVA,
      DamageCause.HOT_FLOOR, DamageCause.CAMPFIRE);
  private final MutationStore.PlayerSlot<List<String>> plated = MutationStore.player(this, "plates", DataCodecs.STRING_LIST, 16_384);

  public MasonryPlating(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_ingot"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().platesByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().armorCapByLevel, level)), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** The armor one plate of {@code block} gives, from the block's hardness and never above the per-plate cap. */
  public int plateArmor(Id block) {
    double hardness = AdaptApi.platform().host().items().blockHardness(block);
    return (int) Math.min(getConfig().plateArmorCap, Math.round(Math.sqrt(Math.max(0D, hardness)) * getConfig().armorPerRootHardness));
  }

  /** The armor of {@code plates} worn at {@code level}. */
  public double armor(List<Id> plates, int level) {
    int sum = 0;
    for (Id plate : plates) {
      sum += plateArmor(plate);
    }
    return Math.min(sum, byLevel(getConfig().armorCapByLevel, level));
  }

  public boolean fireproof(List<Id> plates) {
    for (Id plate : plates) {
      for (String marker : getConfig().fireproofMarkers) {
        if (plate.path().contains(marker)) {
          return true;
        }
      }
    }
    return false;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (e.protectionProbe() || level <= 0 || !(e.clicked() instanceof MobRef golem)) {
      return;
    }
    Optional<GolemHandle> handle = GolemancyRuntime.handle(golem);
    ItemRef hand = player.inventory().hand(e.hand());
    if (handle.isEmpty() || !handle.get().owner().equals(player.uuid()) || hand == null || hand.isEmpty() || !plate(hand.type())) {
      return;
    }
    int room = byLevel(getConfig().platesByLevel, level) - plates(player, handle.get().id()).size();
    if (room <= 0) {
      HudStatus.show(player, Text.key(getLocalizationKey() + ".full").resolve(player));
      return;
    }
    fire(player, golem, golem.location(), false, new Fit(handle.get(), hand, e.hand(), Math.min(room, hand.amount())));
  }

  @Override
  public Outcome run(BlockUse use) {
    Fit fit = context(Fit.class);
    PlayerRef player = use.player();
    if (fit == null || !(use.target() instanceof MobRef golem)) {
      return Outcome.MISSED;
    }
    List<Id> worn = new ArrayList<>(plates(player, fit.handle().id()));
    Id type = fit.hand().type();
    for (int plate = 0; plate < fit.count(); plate++) {
      worn.add(type);
    }
    if (!store(player, fit.handle().id(), worn)) {
      return Outcome.MISSED;
    }
    if (player.gameMode().isSurvivalLike()) {
      int kept = fit.hand().amount() - fit.count();
      fit.hand().setAmount(Math.max(0, kept));
      player.inventory().setHand(fit.slot(), kept > 0 ? fit.hand() : AdaptApi.platform().host().items().empty());
    }
    apply(golem, worn, use.level());
    cue(golem.location().add(0D, 1D, 0D), type, false, player);
    return Outcome.QUIET;
  }

  /** A heavy hit knocks the newest plate off, and fire passes a golem in obsidian or blackstone plates. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof MobRef golem)) {
      return;
    }
    Optional<GolemHandle> handle = GolemancyRuntime.handle(golem);
    PlayerRef owner = handle.isEmpty() ? null : AdaptApi.platform().host().player(handle.get().owner());
    if (owner == null || getActiveLevel(owner) <= 0) {
      return;
    }
    List<Id> worn = plates(owner, handle.get().id());
    if (worn.isEmpty()) {
      return;
    }
    if (FIRE.contains(e.cause()) && fireproof(worn)) {
      e.setCancelled(true);
      return;
    }
    if (e.damage() >= getConfig().plateBreakDamage) {
      Id off = worn.remove(worn.size() - 1);
      store(owner, handle.get().id(), worn);
      golem.world().dropItemNaturally(golem.location().add(0D, 1D, 0D).position(), AdaptApi.platform().host().items().create(off));
      apply(golem, worn, getActiveLevel(owner));
      cue(golem.location().add(0D, 1D, 0D), off, true, owner);
    }
  }

  /** The plates drop once with the golem, never again. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    if (!(e.entity() instanceof MobRef golem)) {
      return;
    }
    Optional<GolemHandle> handle = GolemancyRuntime.handle(golem);
    PlayerRef owner = handle.isEmpty() ? null : AdaptApi.platform().host().player(handle.get().owner());
    List<Id> worn = owner == null ? List.of() : plates(owner, handle.get().id());
    if (worn.isEmpty()) {
      return;
    }
    ItemOps items = AdaptApi.platform().host().items();
    for (Id plate : worn) {
      e.drops().add(items.create(plate));
    }
    store(owner, handle.get().id(), List.of());
  }

  @Override
  public void onTick() {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return;
    }
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef owner = data.player();
      int level = owner == null ? 0 : getActiveLevel(owner);
      if (level <= 0) {
        continue;
      }
      for (GolemHandle handle : registry.get().loadedOf(owner.uuid())) {
        List<Id> worn = plates(owner, handle.id());
        MobRef body = handle.entity();
        if (!worn.isEmpty() && body != null && body.isValid()) {
          AdaptApi.scheduler().runEntity(body, () -> {
            apply(body, worn, level);
            show(body, worn, owner);
          });
        }
      }
    }
  }

  private void apply(LivingRef golem, List<Id> worn, int level) {
    golem.setTransientModifier(Attributes.ARMOR, new AttributeMod(ARMOR_KEY, armor(worn, level), AttributeOperation.ADD_VALUE));
    golem.setTransientModifier(Attributes.KNOCKBACK_RESISTANCE, new AttributeMod(KNOCKBACK_KEY,
        worn.size() >= getConfig().knockbackPlates ? 1D : 0D, AttributeOperation.ADD_VALUE));
  }

  private boolean plate(Id type) {
    ItemOps items = AdaptApi.platform().host().items();
    return items.isBlock(type) && items.blockHardness(type) > 0F;
  }

  private List<Id> plates(PlayerRef owner, UUID golem) {
    List<String> entries = plated.get(owner);
    List<Id> worn = new ArrayList<>();
    if (entries == null) {
      return worn;
    }
    String prefix = golem + "=";
    for (String entry : entries) {
      if (entry.startsWith(prefix) && entry.length() > prefix.length()) {
        for (String plate : entry.substring(prefix.length()).split(",")) {
          worn.add(Id.parse(plate));
        }
      }
    }
    return worn;
  }

  private boolean store(PlayerRef owner, UUID golem, List<Id> worn) {
    List<String> entries = new ArrayList<>(plated.getOr(owner, ArrayList::new));
    entries.removeIf((String entry) -> entry.startsWith(golem + "="));
    if (!worn.isEmpty()) {
      StringJoiner joined = new StringJoiner(",");
      for (Id plate : worn) {
        joined.add(plate.toString());
      }
      entries.add(golem + "=" + joined);
    }
    return plated.set(owner, entries);
  }

  /** One typed block id per mount keeps long material names intact. Maintenance pulses stay silent. */
  static FxArgs plateArgs(List<Id> worn) {
    int mounts = Math.min(8, worn.size());
    FxArgs.Builder args = FxArgs.builder().integer("count", mounts);
    for (int i = 0; i < mounts; i++) {
      args.id("plate" + i, worn.get(i));
    }
    return args.build();
  }

  private void show(EntityRef golem, List<Id> worn, PlayerRef owner) {
    cue(golem, new FxCue(ArchitectDeclarations.Cues.MASONRY_PLATING, plateArgs(worn)),
        FxPriority.AMBIENT, FxKind.AESTHETIC, owner, (FxEmitter plain) -> {
        });
  }

  private void cue(Loc at, Id block, boolean off, PlayerRef player) {
    BlockStateRef state = AdaptApi.platform().host().items().blockState(block);
    cue(at, new FxCue(ArchitectDeclarations.Cues.MASONRY_PLATING, FxArgs.builder().id("block", block)
        .flag("off", off).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter plain) -> {
          if (state != null) {
            plain.burst(Particles.blockCrack(state), off ? 12 : 8, 0.5D);
          }
          plain.sound(off ? Sounds.BLOCK_STONE_BREAK : Sounds.BLOCK_ANVIL_PLACE, 0.8F, off ? 1.0F : 1.2F);
        });
  }

  private record Fit(GolemHandle handle, ItemRef hand, Hand slot, int count) {
  }

  @ConfigDescription("Bolt building blocks onto your golems as armor plates; harder blocks protect more and heavy hits knock plates off.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Plates one golem wears at levels 1, 2 and 3.", impact = "Higher values allow thicker armor.")
    int[] platesByLevel = {4, 6, 8};
    @ConfigDoc(value = "Most armor the plates give at levels 1, 2 and 3.", impact = "Higher values let heavy plates stack further.")
    double[] armorCapByLevel = {10D, 15D, 20D};
    @ConfigDoc(value = "Armor per square root of a block's hardness.", impact = "Higher values armor every plate more.")
    double armorPerRootHardness = 1.6D;
    @ConfigDoc(value = "Most armor one plate gives.", impact = "Lower values flatten the gap between obsidian and stone.")
    int plateArmorCap = 6;
    @ConfigDoc(value = "Plates a golem wears before knockback no longer moves it.", impact = "Lower values make knockback immunity cheaper.")
    int knockbackPlates = 4;
    @ConfigDoc(value = "Damage of one hit that knocks a plate off.", impact = "Lower values strip plates from lighter hits.")
    double plateBreakDamage = 5D;
    @ConfigDoc(value = "Block path fragments that make a plate fireproof.", impact = "Adding a fragment lets more blocks shield from fire.")
    String[] fireproofMarkers = {"obsidian", "blackstone"};
  }
}
