package com.nationssmp;

import com.nationssmp.commands.CommandRegistrar;
import com.nationssmp.listeners.*;
import com.nationssmp.managers.*;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * NationsSMP — Main plugin entry point.
 *
 * Initialisation order:
 *  DataManager → NationManager → AnimalCompanionManager
 *  → OathManager → LandManager → MartyrManager → TrophyManager
 *  → LegendaryItemManager → GlitchManager → DragonManager
 *  → Listeners → Commands
 */
public class NationsSMP extends JavaPlugin {

    private DataManager            dataManager;
    private NationManager          nationManager;
    private AnimalCompanionManager animalCompanionManager;
    private OathManager            oathManager;
    private LandManager            landManager;
    private MartyrManager          martyrManager;
    private TrophyManager          trophyManager;
    private LegendaryItemManager   legendaryItemManager;
    private GlitchManager          glitchManager;
    private DragonManager          dragonManager;

    private PlayerDeathListener deathListener;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        dataManager            = new DataManager(this);
        nationManager          = new NationManager(this, dataManager);
        animalCompanionManager = new AnimalCompanionManager(this, nationManager);
        oathManager            = new OathManager(this, nationManager, animalCompanionManager, dataManager);
        landManager            = new LandManager(this, nationManager, dataManager);
        martyrManager          = new MartyrManager(this, nationManager);
        trophyManager          = new TrophyManager(this, nationManager);
        legendaryItemManager   = new LegendaryItemManager(this, nationManager);
        glitchManager          = new GlitchManager(this, nationManager, legendaryItemManager);
        dragonManager          = new DragonManager(this, nationManager);

        deathListener = new PlayerDeathListener(this);
        var pm = getServer().getPluginManager();
        pm.registerEvents(deathListener,                    this);
        pm.registerEvents(new PlayerJoinListener(this),     this);
        pm.registerEvents(new PlayerChatListener(this),     this);
        pm.registerEvents(new InventoryClickListener(this), this);
        pm.registerEvents(new BlockListener(this),          this);
        pm.registerEvents(new WorldChangeListener(this),    this);

        CommandRegistrar.registerAll(this);

        getLogger().info("NationsSMP enabled — the nations rise!");
    }

    @Override
    public void onDisable() {
        if (nationManager  != null) nationManager.saveAll();
        if (glitchManager  != null) glitchManager.shutdown();
        getLogger().info("NationsSMP disabled — the nations rest.");
    }

    public DataManager            getDataManager()            { return dataManager; }
    public NationManager          getNationManager()          { return nationManager; }
    public AnimalCompanionManager getAnimalCompanionManager() { return animalCompanionManager; }
    public OathManager            getOathManager()            { return oathManager; }
    public LandManager            getLandManager()            { return landManager; }
    public MartyrManager          getMartyrManager()          { return martyrManager; }
    public TrophyManager          getTrophyManager()          { return trophyManager; }
    public LegendaryItemManager   getLegendaryItemManager()   { return legendaryItemManager; }
    public GlitchManager          getGlitchManager()          { return glitchManager; }
    public DragonManager          getDragonManager()          { return dragonManager; }
    public PlayerDeathListener    getDeathListener()          { return deathListener; }
}
