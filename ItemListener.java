package com.tame.banitem;

import com.destroystokyo.paper.event.player.PlayerArmorChangeEvent;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockCookEvent;
import org.bukkit.event.block.BlockDispenseArmorEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.FurnaceSmeltEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPickupArrowEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.LootGenerateEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

final class ItemListener implements Listener {

    private final TameBanItem plugin;

    ItemListener(TameBanItem plugin) {
        this.plugin = plugin;
    }

    private boolean enforced(Rule rule, Player player) {
        return rule.appliesIn(player.getWorld()) && !plugin.bypass().has(player, rule);
    }

    private Rule useRule(ItemStack item) {
        Rule rule = plugin.rules().of(item);
        return rule != null && rule.useBlocked() ? rule : null;
    }

    private Rule craftRule(ItemStack item) {
        Rule rule = plugin.rules().of(item);
        return rule != null && rule.craftBlocked() ? rule : null;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareCraft(PrepareItemCraftEvent event) {
        if (!plugin.active()) {
            return;
        }
        ItemStack result = event.getInventory().getResult();
        Rule rule = craftRule(result);
        if (rule == null) {
            return;
        }
        if (event.getView().getPlayer() instanceof Player player) {
            if (!enforced(rule, player)) {
                return;
            }
            plugin.notice(player, "no-craft", rule, result.getType(), 0);
        }
        event.getInventory().setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (!plugin.active()) {
            return;
        }
        Rule rule = craftRule(event.getInventory().getResult());
        if (rule != null && event.getWhoClicked() instanceof Player player && enforced(rule, player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent event) {
        if (!plugin.active()) {
            return;
        }
        Rule rule = craftRule(event.getResult());
        if (rule != null && rule.appliesIn(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSmithing(PrepareSmithingEvent event) {
        if (!plugin.active()) {
            return;
        }
        Rule rule = craftRule(event.getResult());
        if (rule != null && blockedFor(rule, event.getView().getPlayer())) {
            event.setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onResultClick(InventoryClickEvent event) {
        if (!plugin.active() || event.getSlotType() != InventoryType.SlotType.RESULT) {
            return;
        }
        InventoryType type = event.getInventory().getType();
        if (type != InventoryType.MERCHANT && type != InventoryType.STONECUTTER && type != InventoryType.LOOM
                && type != InventoryType.CARTOGRAPHY) {
            return;
        }
        ItemStack result = event.getCurrentItem();
        Rule rule = craftRule(result);
        if (rule != null && event.getWhoClicked() instanceof Player player && enforced(rule, player)) {
            event.setCancelled(true);
            plugin.notice(player, "no-craft", rule, result.getType(), 0);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSmelt(FurnaceSmeltEvent event) {
        if (!plugin.active()) {
            return;
        }
        Rule rule = craftRule(event.getResult());
        if (rule != null && rule.appliesIn(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCook(BlockCookEvent event) {
        if (!plugin.active()) {
            return;
        }
        Rule rule = craftRule(event.getResult());
        if (rule != null && rule.appliesIn(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    private boolean blockedFor(Rule rule, HumanEntity viewer) {
        return !(viewer instanceof Player player) || enforced(rule, player);
    }


    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!plugin.active() || !(event.getEntity() instanceof Player player)) {
            return;
        }
        ItemStack stack = event.getItem().getItemStack();
        Rule rule = plugin.rules().of(stack);
        if (rule == null || !enforced(rule, player)) {
            return;
        }
        if (rule.pickupBlocked()) {
            event.setCancelled(true);
            plugin.notice(player, "no-pickup", rule, stack.getType(), stack.getAmount());
            return;
        }
        if (rule.limit < 0) {
            return;
        }
        int room = rule.limit - plugin.enforcer().carried(player, rule);
        if (room >= stack.getAmount()) {
            return;
        }
        event.setCancelled(true);
        if (room > 0) {
            ItemStack give = stack.clone();
            give.setAmount(room);
            int leftover = 0;
            for (ItemStack left : player.getInventory().addItem(give).values()) {
                leftover += left.getAmount();
            }
            int added = room - leftover;
            if (added > 0) {
                ItemStack rest = stack.clone();
                rest.setAmount(stack.getAmount() - added);
                event.getItem().setItemStack(rest);
            }
        }
        plugin.notice(player, "limit", rule, stack.getType(), stack.getAmount());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onArrowPickup(PlayerPickupArrowEvent event) {
        if (!plugin.active()) {
            return;
        }
        ItemStack stack = event.getItem().getItemStack();
        Rule rule = plugin.rules().of(stack);
        Player player = event.getPlayer();
        if (rule != null && rule.pickupBlocked() && enforced(rule, player)) {
            event.setCancelled(true);
            plugin.notice(player, "no-pickup", rule, stack.getType(), stack.getAmount());
        }
    }


    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        ItemStack item = event.getItem();
        if (item == null || !plugin.active() || event.useItemInHand() == Event.Result.DENY) {
            return;
        }
        Rule rule = useRule(item);
        if (rule == null || !enforced(rule, event.getPlayer())) {
            return;
        }
        event.setUseItemInHand(Event.Result.DENY);
        plugin.notice(event.getPlayer(), "no-use", rule, item.getType(), 0);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (!plugin.active()) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItem(event.getHand());
        Rule rule = useRule(item);
        if (rule != null && enforced(rule, player)) {
            event.setCancelled(true);
            plugin.notice(player, "no-use", rule, item.getType(), 0);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (!plugin.active() || !(event.getEntity() instanceof Player player)) {
            return;
        }
        ItemStack used = event.getBow();
        Rule rule = useRule(used);
        if (rule == null) {
            used = event.getConsumable();
            rule = useRule(used);
        }
        if (rule != null && used != null && enforced(rule, player)) {
            event.setCancelled(true);
            plugin.notice(player, "no-use", rule, used.getType(), 0);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        if (!plugin.active()) {
            return;
        }
        Rule rule = useRule(event.getItem());
        if (rule != null && enforced(rule, event.getPlayer())) {
            event.setCancelled(true);
            plugin.notice(event.getPlayer(), "no-use", rule, event.getItem().getType(), 0);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwing(EntityDamageByEntityEvent event) {
        if (!plugin.active() || !(event.getDamager() instanceof Player player)) {
            return;
        }
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && cause != EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) {
            return;
        }
        ItemStack held = player.getInventory().getItemInMainHand();
        Rule rule = useRule(held);
        if (rule != null && Rules.isMelee(held.getType()) && enforced(rule, player)) {
            event.setCancelled(true);
            plugin.notice(player, "no-use", rule, held.getType(), 0);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (!plugin.active()) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack held = player.getInventory().getItemInMainHand();
        Rule rule = useRule(held);
        if (rule != null && Rules.isMelee(held.getType()) && enforced(rule, player)) {
            event.setCancelled(true);
            plugin.notice(player, "no-use", rule, held.getType(), 0);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTotem(EntityResurrectEvent event) {
        if (!plugin.active() || !(event.getEntity() instanceof Player player)) {
            return;
        }
        EquipmentSlot hand = event.getHand();
        if (hand == null) {
            return;
        }
        ItemStack totem = player.getInventory().getItem(hand);
        Rule rule = useRule(totem);
        if (rule != null && enforced(rule, player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        if (!plugin.active()) {
            return;
        }
        Rule rule = useRule(event.getItem());
        if (rule != null && rule.appliesIn(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDispenseArmor(BlockDispenseArmorEvent event) {
        if (!plugin.active() || !plugin.rules().anyWear()) {
            return;
        }
        Rule rule = plugin.rules().of(event.getItem());
        if (rule != null && rule.banWear && event.getTargetEntity() instanceof Player player
                && enforced(rule, player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onArmorClick(InventoryClickEvent event) {
        if (!plugin.active() || !plugin.rules().anyWear() || event.getSlotType() != InventoryType.SlotType.ARMOR
                || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        ItemStack incoming = switch (event.getClick()) {
            case NUMBER_KEY -> hotbarItem(player, event.getHotbarButton());
            case SWAP_OFFHAND -> player.getInventory().getItemInOffHand();
            default -> event.getCursor();
        };
        Rule rule = plugin.rules().of(incoming);
        if (rule != null && rule.banWear && enforced(rule, player)) {
            event.setCancelled(true);
            plugin.notice(player, "no-wear", rule, incoming.getType(), incoming.getAmount());
        }
    }

    private static ItemStack hotbarItem(Player player, int button) {
        return button >= 0 && button <= 8 ? player.getInventory().getItem(button) : null;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onArmorChange(PlayerArmorChangeEvent event) {
        if (!plugin.active() || !plugin.rules().anyWear()) {
            return;
        }
        Player player = event.getPlayer();
        Rule rule = plugin.rules().of(event.getNewItem());
        if (rule != null && rule.banWear && enforced(rule, player)) {
            plugin.enforcer().checkWornSoon(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClickCheck(InventoryClickEvent event) {
        if (!plugin.active() || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Enforcer enforcer = plugin.enforcer();
        if (enforcer.relevant(event.getCurrentItem()) || enforcer.relevant(event.getCursor())
                || (event.getClick() == ClickType.NUMBER_KEY
                && enforcer.relevant(hotbarItem(player, event.getHotbarButton())))) {
            enforcer.sweepSoon(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDragCheck(InventoryDragEvent event) {
        if (!plugin.active() || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (plugin.enforcer().relevant(event.getOldCursor())) {
            plugin.enforcer().sweepSoon(player);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onMobDeath(EntityDeathEvent event) {
        if (!plugin.active() || !plugin.rules().anyExist() || event.getEntity() instanceof Player) {
            return;
        }
        World world = event.getEntity().getWorld();
        Rules rules = plugin.rules();
        event.getDrops().removeIf(drop -> {
            Rule rule = rules.of(drop);
            return rule != null && rule.banExist && rule.appliesIn(world);
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockDrop(BlockDropItemEvent event) {
        if (!plugin.active() || !plugin.rules().anyExist()) {
            return;
        }
        World world = event.getBlock().getWorld();
        Rules rules = plugin.rules();
        event.getItems().removeIf(drop -> {
            Rule rule = rules.of(drop.getItemStack());
            return rule != null && rule.banExist && rule.appliesIn(world);
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLoot(LootGenerateEvent event) {
        if (!plugin.active() || !plugin.rules().anyExist()) {
            return;
        }
        Rules rules = plugin.rules();
        event.getLoot().removeIf(item -> {
            Rule rule = rules.of(item);
            return rule != null && rule.banExist && rule.appliesIn(event.getWorld());
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHopperMove(InventoryMoveItemEvent event) {
        if (!plugin.active() || !plugin.rules().anyExist()) {
            return;
        }
        Rule rule = plugin.rules().of(event.getItem());
        if (rule == null || !rule.banExist) {
            return;
        }
        World world = worldOf(event.getSource());
        if (world == null) {
            world = worldOf(event.getDestination());
        }
        if (world != null && rule.appliesIn(world)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHopperPickup(InventoryPickupItemEvent event) {
        if (!plugin.active() || !plugin.rules().anyExist()) {
            return;
        }
        Rule rule = plugin.rules().of(event.getItem().getItemStack());
        if (rule != null && rule.banExist && rule.appliesIn(event.getItem().getWorld())) {
            event.setCancelled(true);
        }
    }

    private static World worldOf(Inventory inventory) {
        Location location = inventory.getLocation();
        return location == null ? null : location.getWorld();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        if (!plugin.active() || !plugin.rules().anyExist() || !(event.getPlayer() instanceof Player player)) {
            return;
        }
        Inventory inventory = event.getInventory();
        if (inventory.getType() == InventoryType.ENDER_CHEST) {
            plugin.enforcer().sweepEnderChest(player);
            return;
        }
        if (!plugin.settings().scanContainers()) {
            return;
        }

        InventoryHolder holder = inventory.getHolder(false);
        boolean realContainer = holder instanceof BlockState || holder instanceof DoubleChest
                || (holder instanceof Entity && !(holder instanceof HumanEntity));
        if (!realContainer) {
            return;
        }
        boolean[] flags = plugin.bypass().flags(player);
        if (Bypass.all(flags)) {
            return;
        }
        Enforcer enforcer = plugin.enforcer();
        Tally tally = new Tally();
        enforcer.stripInventory(inventory, player.getWorld(), flags, tally);
        if (tally.count > 0) {
            enforcer.report(player, tally, "a container at " + describe(inventory.getLocation()));
        }
    }

    private static String describe(Location location) {
        if (location == null || location.getWorld() == null) {
            return "an unknown place";
        }
        return location.getWorld().getName() + " " + location.getBlockX() + " " + location.getBlockY() + " "
                + location.getBlockZ();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (plugin.rulesBroken() && player.hasPermission(TameBanItem.ADMIN)) {
                plugin.messages().send(player, "rules-broken");
            }
            if (!plugin.active()) {
                return;
            }
            Enforcer enforcer = plugin.enforcer();
            if (plugin.rules().needsSweep()) {
                enforcer.sweep(player);
            }
            enforcer.sweepEnderChest(player);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.bypass().forget(event.getPlayer().getUniqueId());
        plugin.messages().forget(event.getPlayer().getUniqueId());
    }
}
