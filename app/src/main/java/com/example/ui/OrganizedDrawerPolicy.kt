package com.example.ui

internal enum class DrawerDestination(val label: String, val colorIndex: Int) {
    PRICES("Consultar Preços", 0),
    PROMOTIONS("Promoções", 1),
    CAMPAIGNS("Campanhas", 2),
    FLYERS("Encartes", 3),
    NEW_PRODUCTS("Produtos Novos", 4),
    CATEGORIES("Categorias", 0),
    TRAINING("Treinamento", 3),
    STORES("Nossas Lojas", 2),
    MASTER("Painel Mestre", 1),
    ADMIN("Painel Administrativo", 1),
    SETTINGS("Configurações", 0),
    ABOUT("Sobre", 2),
    VERSION("Versão instalada", 0),
    LOGOUT("Sair", 1)
}
internal data class DrawerPermissions(
    val signedIn: Boolean, val role: String, val prices: Boolean, val promotions: Boolean,
    val campaigns: Boolean, val flyers: Boolean, val newProducts: Boolean, val training: Boolean,
    val stores: Boolean, val avaria: Boolean
)
internal data class DrawerMenuGroup(val title: String, val destinations: List<DrawerDestination>)
internal data class DrawerMenuPlan(val groups: List<DrawerMenuGroup>, val pinAvaria: Boolean)
internal fun organizedDrawerPlan(p: DrawerPermissions): DrawerMenuPlan {
    val consultation = buildList {
        if(p.prices)add(DrawerDestination.PRICES)
        if(p.promotions)add(DrawerDestination.PROMOTIONS)
        if(p.signedIn&&p.campaigns)add(DrawerDestination.CAMPAIGNS)
        if(p.flyers)add(DrawerDestination.FLYERS)
        if(p.signedIn&&p.role=="mestre"&&p.newProducts)add(DrawerDestination.NEW_PRODUCTS)
    }
    val operational=buildList {
        add(DrawerDestination.CATEGORIES)
        if(p.training)add(DrawerDestination.TRAINING)
        if(p.stores)add(DrawerDestination.STORES)
    }
    val management=buildList {
        if(p.signedIn&&p.role=="mestre")add(DrawerDestination.MASTER)
        else if(p.signedIn&&p.role=="admin")add(DrawerDestination.ADMIN)
        add(DrawerDestination.SETTINGS);add(DrawerDestination.ABOUT);add(DrawerDestination.VERSION)
        if(p.signedIn)add(DrawerDestination.LOGOUT)
    }
    return DrawerMenuPlan(buildList {
        if(consultation.isNotEmpty())add(DrawerMenuGroup("Consultas e ofertas",consultation))
        add(DrawerMenuGroup("Operacional",operational))
        add(DrawerMenuGroup(if(p.signedIn&&p.role in setOf("mestre","admin"))"Administração" else "Aplicativo",management))
    },p.signedIn&&p.avaria)
}
/** Foco and Expressivo have the new navigation icons. Keep existing category and
 * training pictograms in the conventional themes; don't add icons to their rows. */
internal fun organizedDrawerShowsIcon(destination: DrawerDestination, foco: Boolean, expressive: Boolean): Boolean =
    foco || expressive || destination in setOf(DrawerDestination.CATEGORIES,DrawerDestination.TRAINING)
