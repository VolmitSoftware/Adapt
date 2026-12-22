package art.arcane.adapt.content.adaptation.taming.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.content.adaptation.taming.PetBites;
import art.arcane.adapt.content.adaptation.taming.PetFlights;
import art.arcane.adapt.content.adaptation.taming.TameBonds;
import art.arcane.adapt.content.adaptation.taming.TamePackCommand;
import art.arcane.adapt.content.adaptation.taming.TamePetRoles;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.adaptation.taming.TamingAlphasCommand;
import art.arcane.adapt.content.adaptation.taming.TamingBattleBond;
import art.arcane.adapt.content.adaptation.taming.TamingLastBreath;
import art.arcane.adapt.content.adaptation.taming.TamingPackCommand;
import art.arcane.adapt.content.adaptation.taming.TamingWildEmpathy;
import art.arcane.adapt.content.menu.MenuEntry;
import art.arcane.adapt.content.menu.RecordingSession;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.invocation.InvocationOnMock;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TamingHooksTest {
  private static final Id GENERIC = Id.minecraft("generic");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private final List<ChestMenu> opened = new ArrayList<>();
  private final List<Subscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    HostMenus menus = mock(HostMenus.class);
    when(menus.open(any(), any())).thenAnswer((InvocationOnMock invocation) -> {
      opened.add(invocation.getArgument(1));
      return mock(MenuSession.class);
    });
    platform = TestPlatform.builder(data).menus(menus).build();
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 3; z++) {
        platform.world().set(x, 60, z, "stone");
      }
    }
    player = platform.player("Packmaster", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTaming.class, SkillStealth.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    for (Subscription subscription : subscriptions) {
      subscription.cancel();
    }
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aRegisteredCreatureCountsAsAnOwnedPetUntilCancelled() {
    FakeLiving bee = platform.world().add(new FakeLiving(Id.minecraft("bee"), new Loc(platform.world(), 2.5D, 61D, 0.5D)));
    platform.host().track(bee);
    Subscription registration = TamePets.registerPet((EntityRef entity, UUID ownerId) -> entity == bee && ownerId.equals(player.uuid()));

    assertThat(TamePets.isOwnedPet(bee, player.uuid())).isTrue();
    assertThat(TamePets.isOwnedPet(bee, UUID.randomUUID())).isFalse();
    assertThat(TamePets.near(player, 8D)).contains(bee);
    registration.cancel();
    assertThat(TamePets.isOwnedPet(bee, player.uuid())).isFalse();
  }

  @Test
  void combatPetsLeaveOutSittingPetsMountsAndPetsThatCannotFight() {
    Mob wolf = tamed(new Mob(Id.minecraft("wolf"), 2.5D), EntityTrait.TAMEABLE);
    tamed(new Mob(Id.minecraft("parrot"), 2.5D), EntityTrait.TAMEABLE);
    tamed(new Mob(Id.minecraft("horse"), 2.5D), EntityTrait.HORSE);
    Mob cat = tamed(new Mob(Id.minecraft("cat"), 2.5D), EntityTrait.TAMEABLE);
    AdaptApi.platform().host().animals().setSitting(cat, true);

    assertThat(TamePets.combatPets(player, 8D)).containsExactly(wolf);
  }

  @Test
  void petsTakePartWhileThePetPreferenceAcceptsThem() {
    assertThat(TamePets.accepts(upgrade(BloodBond.class), player, Id.minecraft("wolf"))).isTrue();
  }

  @Test
  void aPetLeapTellsTheLeapListenersWithItsOwner() {
    FakeLiving wolf = pet(2.5D);
    AtomicReference<PlayerRef> heard = new AtomicReference<>();
    hold(TamePets.onLeap((LivingRef pet, PlayerRef owner) -> heard.set(pet == wolf ? owner : null)));

    TamePets.leap(wolf, new Loc(platform.world(), 8.5D, 61D, 0.5D), 1D);

    assertThat(heard.get()).isSameAs(player);
  }

  @Test
  void aWhistleSendIsHeardByOneMindThePackCommandAndTheKeyedListeners() {
    mutate();
    learn(OneMind.class, 1);
    Mob wolf = tamed(new Mob(Id.minecraft("wolf"), 2.5D), EntityTrait.TAMEABLE);
    FakeLiving wild = MutationKit.zombie(platform.world(), 5.5D, 61D, 0.5D);
    List<MobRef> mindPets = new ArrayList<>();
    List<MobRef> packPets = new ArrayList<>();
    AtomicReference<LivingRef> keyed = new AtomicReference<>();
    hold(OneMind.onSend((PlayerRef owner, LivingRef target, List<MobRef> pets) -> mindPets.addAll(pets)));
    hold(TamePackCommand.onSend((PlayerRef owner, LivingRef target, List<MobRef> pets, boolean sneaking) -> packPets.addAll(pets)));
    Id key = Id.adapt("test/pack_heard");
    TamingPackCommand.onCommand(key, (PlayerRef owner, LivingRef target) -> keyed.set(target));
    player.holding(whistle().create(CustomItem.Plain.INSTANCE));

    try {
      adapt.post(new PlayerInteractEntityEvent(player, wild, Hand.MAIN_HAND, null));
      platform.scheduler().advance(1);
    } finally {
      TamingPackCommand.onCommand(key, (PlayerRef owner, LivingRef target) -> {
      });
    }

    assertThat(wolf.target()).isSameAs(wild);
    assertThat(mindPets).containsExactly(wolf);
    assertThat(packPets).containsExactly(wolf);
    assertThat(keyed.get()).isSameAs(wild);
  }

  @Test
  void aClaimedSneakWhistleSkipsTheRecall() {
    mutate();
    learn(OneMind.class, 1);
    FakeLiving wolf = pet(30.5D);
    AtomicInteger whistles = new AtomicInteger();
    hold(OneMind.onWhistle((PlayerRef owner, LivingRef aimed) -> whistles.incrementAndGet() > 0));
    player.holding(whistle().create(CustomItem.Plain.INSTANCE));
    player.setSneaking(true);

    use(InteractAction.RIGHT_CLICK_AIR, null);
    platform.scheduler().advance(25);

    assertThat(whistles.get()).isEqualTo(1);
    assertThat(wolf.location().x()).isEqualTo(30.5D);
    assertThat(player.foodLevel()).isEqualTo(20);
  }

  @Test
  void aSneakClickOnAnOwnPetIsOfferedToThePetAimHandlers() {
    mutate();
    learn(OneMind.class, 1);
    FakeLiving wolf = pet(2.5D);
    AtomicReference<LivingRef> aimed = new AtomicReference<>();
    hold(OneMind.onPetAim((PlayerRef owner, LivingRef pet) -> {
      aimed.set(pet);
      return true;
    }));
    player.holding(whistle().create(CustomItem.Plain.INSTANCE));
    player.setSneaking(true);

    adapt.post(new PlayerInteractEntityEvent(player, wolf, Hand.MAIN_HAND, null));
    platform.scheduler().advance(25);

    assertThat(aimed.get()).isSameAs(wolf);
    assertThat(player.foodLevel()).isEqualTo(20);
  }

  @Test
  void aWhistleSendThatFindsNoCreatureOffersTheBlock() {
    mutate();
    learn(OneMind.class, 1);
    AtomicReference<BlockRef> offered = new AtomicReference<>();
    hold(OneMind.onBlockSend((PlayerRef owner, BlockRef block) -> {
      offered.set(block);
      return true;
    }));
    player.holding(whistle().create(CustomItem.Plain.INSTANCE));
    BlockRef stone = platform.world().blockAt(2, 60, 0);

    use(InteractAction.RIGHT_CLICK_BLOCK, stone);

    assertThat(offered.get()).isSameAs(stone);
  }

  @Test
  void menuContributorsAddAToolbarButtonAndAPetPage() {
    mutate();
    learn(OneMind.class, 3);
    Mob rex = tamed(new Mob(Id.minecraft("wolf"), 2.5D), EntityTrait.TAMEABLE);
    rex.setCustomName("Rex", true);
    hold(OneMind.menuEntry(Id.adapt("test/menu"), new OneMind.MenuContributor() {
      @Override
      public MenuEntry petButton(PlayerRef p, LivingRef pet) {
        return MenuEntry.modelled(Id.minecraft("feather"), "gui", "test", "pet").name("Pet Toggle");
      }

      @Override
      public MenuEntry toolbarButton(PlayerRef p) {
        return MenuEntry.modelled(Id.minecraft("compass"), "gui", "test", "toolbar").name("Pack Toggle");
      }
    }));
    player.holding(whistle().create(CustomItem.Plain.INSTANCE));

    use(InteractAction.LEFT_CLICK_AIR, null);
    ChestMenu menu = opened.getFirst();
    RecordingSession session = new RecordingSession(player, menu);
    session.click(ChestMenu.slot(1, 0), ClickKind.RIGHT);

    assertThat(menu.button(ChestMenu.slot(0, 1)).icon().name()).contains("Pack Toggle");
    assertThat(session.menu().button(ChestMenu.slot(0, 4)).icon().name()).contains("Pet Toggle");
  }

  @Test
  void aGuardRadiusHookWidensTheSpotWatchOnly() {
    FakeLiving wolf = pet(2.5D);
    assertThat(TamePetRoles.watchRadius(wolf, 10D)).isEqualTo(10D);

    Subscription wider = TamePetRoles.guardRadius((LivingRef pet) -> 20D);
    Subscription narrower = TamePetRoles.guardRadius((LivingRef pet) -> 4D);

    assertThat(TamePetRoles.watchRadius(wolf, 10D)).isEqualTo(20D);
    wider.cancel();
    narrower.cancel();
    assertThat(TamePetRoles.watchRadius(wolf, 10D)).isEqualTo(10D);
  }

  @Test
  void bloodBondReportsItsSaveAndLetsAnAbilityShortenTheCooldown() {
    mutate();
    BloodBond bond = learn(BloodBond.class, 1);
    Mob wolf = tamed(new Mob(Id.minecraft("wolf"), 40.5D), EntityTrait.TAMEABLE);
    wolf.setHealth(3D);
    List<MobRef> saved = new ArrayList<>();
    hold(BloodBond.onLastStand((PlayerRef owner, MobRef pet) -> saved.add(pet)));
    assertThat(bond.saveReady(wolf)).isTrue();

    adapt.post(new EntityDamageEvent(wolf, DamageCause.ENTITY_ATTACK, GENERIC, 10D, FinalDamage.IDENTITY));

    assertThat(saved).containsExactly(wolf);
    assertThat(TamingLastBreath.saving(wolf)).isTrue();
    assertThat(bond.saveReady(wolf)).isFalse();
    bond.reduceSaveCooldown(player, wolf, 10_000_000L);
    assertThat(bond.saveReady(wolf)).isTrue();
  }

  @Test
  void bloodBondIsNotReadyForAPetWhoseOwnerHasNotMutated() {
    BloodBond bond = upgrade(BloodBond.class);
    profile.getData().getSkillLine("taming").setAdaptation(bond, 3);

    assertThat(bond.saveReady(pet(2.5D))).isFalse();
  }

  @Test
  void extraSharersTakeTheirPartOfTheShareWithoutLoadedPets() {
    mutate();
    BloodBond bond = learn(BloodBond.class, 1);
    double[] pocket = {20D};
    hold(BloodBond.extraSharers((PlayerRef owner) -> List.of(new BloodBond.Sharer() {
      @Override
      public double health() {
        return pocket[0];
      }

      @Override
      public double factor() {
        return 1D;
      }

      @Override
      public void setHealth(double health) {
        pocket[0] = health;
      }
    })));

    EntityDamageEvent hit = adapt.post(new EntityDamageEvent(player, DamageCause.ENTITY_ATTACK, GENERIC, 10D, FinalDamage.IDENTITY));

    double shared = 10D * bond.getSharePercent(1);
    assertThat(pocket[0]).isCloseTo(20D - shared, within(1.0E-9D));
    assertThat(hit.finalDamage()).isCloseTo(10D - shared, within(1.0E-9D));
  }

  @Test
  void aShareRangeHookWidensTheShareRadiusPerPlayer() {
    BloodBond bond = upgrade(BloodBond.class);
    assertThat(bond.getShareRadius(player)).isEqualTo(bond.getShareRadius());

    hold(BloodBond.shareRange((PlayerRef p) -> p == player ? 30D : 0D));

    assertThat(bond.getShareRadius(player)).isEqualTo(30D);
  }

  @Test
  void interceptsShareOneGateAndTellTheInterceptListeners() {
    mutate();
    BloodBond bond = learn(BloodBond.class, 1);
    bond.getConfig().interceptChanceBase = 1D;
    bond.getConfig().maxInterceptChance = 1D;
    FakeLiving wolf = pet(2.5D);
    List<LivingRef> heard = new ArrayList<>();
    hold(BloodBond.onIntercept((PlayerRef owner, LivingRef pet) -> heard.add(pet)));
    FakeProjectile arrow = platform.world().add(new FakeProjectile(Id.minecraft("arrow"), new Loc(platform.world(), 6.5D, 62D, 0.5D)));

    adapt.post(new EntityDamageByEntityEvent(player, arrow, arrow, DamageCause.PROJECTILE, Id.minecraft("arrow"), 6D, false,
        FinalDamage.IDENTITY));

    assertThat(heard).containsExactly(wolf);
    assertThat(bond.tryIntercept(player)).isFalse();
    bond.intercepted(player, wolf);
    assertThat(heard).hasSize(2);
  }

  @Test
  void theInterceptGateOpensOncePerCooldown() {
    BloodBond bond = upgrade(BloodBond.class);

    assertThat(bond.tryIntercept(player)).isTrue();
    assertThat(bond.tryIntercept(player)).isFalse();
  }

  @Test
  void alphaBuffsOnlyPetsOfAMutatedOwner() {
    FakeLiving wolf = pet(2.5D);
    profile.getData().getSkillLine("taming").setAdaptation(upgrade(Alpha.class), 3);
    assertThat(Alpha.buffs(wolf)).isFalse();

    mutate();
    learn(Alpha.class, 1);

    assertThat(Alpha.buffs(wolf)).isTrue();
    assertThat(Alpha.buffs(MutationKit.zombie(platform.world(), 3.5D, 61D, 0.5D))).isFalse();
  }

  @Test
  void aNearOverrideGivesAFarPetTheAuraBonus() {
    mutate();
    Alpha alpha = learn(Alpha.class, 1);
    FakeLiving far = pet(alpha.getAuraRadius(1) + 10D);
    hold(Alpha.nearOverride((PlayerRef owner, LivingRef pet) -> pet == far));

    alpha.onTick();
    platform.scheduler().advance(1);
    alpha.onTick();

    double boost = alpha.getDamageBoost(1);
    assertThat(far.attributeValue(Attributes.ATTACK_DAMAGE))
        .isCloseTo(4D * (1D + (boost * alpha.getConfig().nearMultiplier)), within(1.0E-9D));
  }

  @Test
  void rideBonusIsTheBondedMountsGrowthAndNothingForOtherMounts() {
    mutate();
    Alpha alpha = learn(Alpha.class, 1);
    FakeLiving horse = horse();
    FakeLiving other = horse();
    alpha.bond(player, horse);
    platform.scheduler().advance(1);
    horse.data().set(TameBonds.MOUNT_RIDDEN, 500D);
    other.data().set(TameBonds.MOUNT_RIDDEN, 500D);

    assertThat(alpha.rideBonus(horse, player)).isCloseTo(alpha.growth(500D, alpha.getGrowthCap(1)), within(1.0E-9D));
    assertThat(alpha.rideBonus(other, player)).isZero();
  }

  @Test
  void creditKillRunsBattleBondForTheOwnersPet() {
    TamingBattleBond bond = original(TamingBattleBond.class, 1);
    FakeLiving wolf = pet(2.5D);
    FakeLiving stray = MutationKit.zombie(platform.world(), 3.5D, 61D, 0.5D);

    bond.creditKill(player, stray);
    assertThat(player.effect(Id.minecraft("regeneration"))).isNull();
    bond.creditKill(player, wolf);

    assertThat(player.effect(Id.minecraft("regeneration"))).isNotNull();
  }

  @Test
  void applyBuffsGivesBattleBondsEffects() {
    FakeLiving wolf = pet(2.5D);

    TamingBattleBond.applyBuffs(wolf, 0, 40, false, false);

    assertThat(wolf.effect(Id.minecraft("strength"))).isNotNull();
    assertThat(wolf.effect(Id.minecraft("speed"))).isNull();
  }

  @Test
  void tameChanceIsWildEmpathysOddsForASpeciesItHelps() {
    TamingWildEmpathy empathy = original(TamingWildEmpathy.class, 0);
    assertThat(empathy.tameChance(player, Id.minecraft("wolf"))).isZero();

    original(TamingWildEmpathy.class, 2);

    assertThat(empathy.tameChance(player, Id.minecraft("wolf"))).isEqualTo(empathy.getTamingOdds(2));
    assertThat(empathy.tameChance(player, Id.minecraft("zombie"))).isZero();
  }

  @Test
  void lastBreathSavingLastsForTheHeldWindow() {
    FakeLiving wolf = pet(2.5D);
    assertThat(TamingLastBreath.saving(wolf)).isFalse();

    TamingLastBreath.holdSaving(wolf, 20);
    assertThat(TamingLastBreath.saving(wolf)).isTrue();
    TamingLastBreath.holdSaving(wolf, 0);

    assertThat(TamingLastBreath.saving(wolf)).isFalse();
  }

  @Test
  void alphasCommandSendsPetsAndNamesTheMarkedTarget() {
    TamingAlphasCommand command = original(TamingAlphasCommand.class, 1);
    Mob wolf = tamed(new Mob(Id.minecraft("wolf"), 2.5D), EntityTrait.TAMEABLE);
    FakeLiving wild = MutationKit.zombie(platform.world(), 5.5D, 61D, 0.5D);
    assertThat(command.markedTarget(player)).isNull();

    int sent = TamingAlphasCommand.send(player, wild, 16D);
    platform.scheduler().advance(1);

    assertThat(sent).isEqualTo(1);
    assertThat(wolf.target()).isSameAs(wild);
    assertThat(command.markedTarget(player)).isSameAs(wild);
    assertThat(TamingAlphasCommand.send(player, wolf, 16D)).isZero();
  }

  @Test
  void fetchItemsLaysTheDropsAtThePetForTheOwner() {
    mutate();
    OneMind oneMind = learn(OneMind.class, 1);
    FakeLiving wolf = pet(2.5D);

    oneMind.fetchItems(player, wolf, List.of(new FakeItem(Id.minecraft("diamond"), 2)));

    List<EntityRef> drops = platform.world().entitiesIn(Box.around(wolf.location().position(), 1D, 1D, 1D),
        (EntityRef entity) -> entity instanceof ItemEntityRef);
    assertThat(drops).hasSize(1);
    assertThat(((ItemEntityRef) drops.getFirst()).owner()).isEqualTo(player.uuid());
  }

  @Test
  void aTrackedFlightTakesNoFallDamageAndLandsOnce() {
    FakeLiving wolf = pet(2.5D);
    wolf.setOnGround(false);
    AtomicInteger landed = new AtomicInteger();

    PetFlights.track(wolf, player, 40, (LivingRef pet) -> landed.incrementAndGet());
    platform.scheduler().advance(3);
    EntityDamageEvent fall = adapt.post(new EntityDamageEvent(wolf, DamageCause.FALL, GENERIC, 6D, FinalDamage.IDENTITY));
    wolf.setOnGround(true);
    platform.scheduler().advance(3);
    EntityDamageEvent later = adapt.post(new EntityDamageEvent(wolf, DamageCause.FALL, GENERIC, 6D, FinalDamage.IDENTITY));

    assertThat(fall.isCancelled()).isTrue();
    assertThat(landed.get()).isEqualTo(1);
    assertThat(later.isCancelled()).isFalse();
  }

  @Test
  void aFlightEndsAtItsTickLimit() {
    FakeLiving wolf = pet(2.5D);
    wolf.setOnGround(false);
    AtomicInteger landed = new AtomicInteger();

    PetFlights.track(wolf, player, 5, (LivingRef pet) -> landed.incrementAndGet());
    platform.scheduler().advance(10);

    assertThat(landed.get()).isEqualTo(1);
  }

  @Test
  void aMarkedBiteDealsItsBonusOnceAndPlayersTakeTheirShare() {
    FakeLiving wolf = pet(2.5D);
    FakeLiving wild = MutationKit.zombie(platform.world(), 3.5D, 61D, 0.5D);
    FakePlayer rival = platform.player("Rival", 3.5D, 61D, 1.5D);
    long until = System.currentTimeMillis() + 10_000L;

    PetBites.markBonus(wolf, null, 4D, 0.5D, until, true);
    EntityDamageByEntityEvent first = bite(wolf, wild, 3D);
    EntityDamageByEntityEvent second = bite(wolf, wild, 3D);
    PetBites.markBonus(wolf, rival.uuid(), 4D, 0.5D, until, false);
    EntityDamageByEntityEvent elsewhere = bite(wolf, wild, 3D);
    EntityDamageByEntityEvent rivalBite = bite(wolf, rival, 3D);

    assertThat(first.damage()).isEqualTo(7D);
    assertThat(second.damage()).isEqualTo(3D);
    assertThat(elsewhere.damage()).isEqualTo(3D);
    assertThat(rivalBite.damage()).isEqualTo(5D);
  }

  private EntityDamageByEntityEvent bite(LivingRef pet, LivingRef victim, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(victim, pet, pet, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"),
        damage, false, FinalDamage.IDENTITY));
  }

  private void hold(Subscription subscription) {
    subscriptions.add(subscription);
  }

  private BeastmastersWhistle whistle() {
    return (BeastmastersWhistle) upgrade(OneMind.class).getTools().getFirst();
  }

  private PlayerInteractEvent use(InteractAction action, BlockRef block) {
    return adapt.post(new PlayerInteractEvent(player, action, Hand.MAIN_HAND, player.inventory().mainHand(), block, null, null,
        UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private FakeLiving horse() {
    FakeLiving horse = platform.world().add(new FakeLiving(Id.minecraft("horse"), new Loc(platform.world(), 3.5D, 61D, 0.5D)));
    horse.trait(EntityTrait.HORSE);
    horse.trait(EntityTrait.TAMEABLE);
    horse.setTameOwner(player.uuid());
    platform.host().track(horse);
    return horse;
  }

  private Mob tamed(Mob mob, EntityTrait kind) {
    platform.world().add(mob);
    mob.trait(kind);
    mob.trait(EntityTrait.TAMEABLE);
    mob.setTameOwner(player.uuid());
    mob.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    mob.setHealth(20D);
    platform.host().track(mob);
    return mob;
  }

  private FakeLiving pet(double x) {
    FakeLiving wolf = platform.world().add(new FakeLiving(Id.minecraft("wolf"), new Loc(platform.world(), x, 61D, 0.5D)));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(player.uuid());
    wolf.setAttributeBase(Attributes.ATTACK_DAMAGE, 4D);
    wolf.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    wolf.setHealth(20D);
    platform.host().track(wolf);
    return wolf;
  }

  private void mutate() {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("taming", "stealth")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("taming"), registry.getSkill("stealth"), "Packmaster"))
        .isEqualTo(SkillMutations.Result.MUTATED);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A upgrade = upgrade(type);
    profile.getData().getSkillLine("taming").setAdaptation(upgrade, level);
    return upgrade;
  }

  private <A extends Adaptation<?>> A upgrade(Class<A> type) {
    return SkillHost.of(registry.getSkill("taming")).getUpgrades().stream().filter(type::isInstance).map(type::cast).findFirst()
        .orElseThrow();
  }

  private <A extends Adaptation<?>> A original(Class<A> type, int level) {
    A adaptation = registry.getSkill("taming").getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst()
        .orElseThrow();
    profile.getData().getSkillLine("taming").setAdaptation(adaptation, level);
    return adaptation;
  }

  private final class Mob extends FakeLiving implements MobRef {
    private LivingRef target;

    private Mob(Id type, double x) {
      super(type, new Loc(platform.world(), x, 61D, 0.5D));
    }

    @Override
    public LivingRef target() {
      return target;
    }

    @Override
    public void setTarget(LivingRef target) {
      this.target = target;
    }

    @Override
    public boolean isAware() {
      return true;
    }

    @Override
    public void setAware(boolean aware) {
    }

    @Override
    public boolean pathTo(Loc destination, double speed) {
      return true;
    }

    @Override
    public boolean hasPath() {
      return false;
    }

    @Override
    public void stopPathing() {
    }

    @Override
    public void lookAt(Loc target) {
    }

    @Override
    public boolean rangedAttack(LivingRef target) {
      return false;
    }

    @Override
    public boolean isPlayerCreated() {
      return false;
    }

    @Override
    public void setPlayerCreated(boolean created) {
    }

    @Override
    public int weatheringStage() {
      return 0;
    }

    @Override
    public boolean isWaxed() {
      return false;
    }

    @Override
    public void setWeathering(int stage, boolean waxed) {
    }

    @Override
    public CopperGolemState copperGolemState() {
      return CopperGolemState.IDLE;
    }

    @Override
    public void setCopperGolemState(CopperGolemState state) {
    }

    @Override
    public void setBurnsInDaylight(boolean burns) {
    }

    @Override
    public MobGoalsRef goals() {
      return null;
    }
  }
}
