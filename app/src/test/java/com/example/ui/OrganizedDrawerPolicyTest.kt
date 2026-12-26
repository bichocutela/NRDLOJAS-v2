package com.example.ui

import org.junit.Assert.*
import org.junit.Test

class OrganizedDrawerPolicyTest {
    private fun access(role:String="mestre",signedIn:Boolean=true) = DrawerPermissions(
        signedIn,role,prices=true,promotions=true,campaigns=true,flyers=true,newProducts=true,
        training=true,stores=true,avaria=true
    )
    @Test fun masterMatchesApprovedSectionsAndKeepsAvariaPinned() {
        val plan=organizedDrawerPlan(access())
        assertEquals(listOf("Consultas e ofertas","Operacional","Administração"),plan.groups.map{it.title})
        assertEquals(listOf(DrawerDestination.PRICES,DrawerDestination.PROMOTIONS,DrawerDestination.CAMPAIGNS,
            DrawerDestination.FLYERS,DrawerDestination.NEW_PRODUCTS),plan.groups.first().destinations)
        assertEquals(listOf(DrawerDestination.CATEGORIES,DrawerDestination.TRAINING,DrawerDestination.STORES),plan.groups[1].destinations)
        assertEquals(listOf(DrawerDestination.MASTER,DrawerDestination.SETTINGS,DrawerDestination.ABOUT,
            DrawerDestination.VERSION,DrawerDestination.LOGOUT),plan.groups.last().destinations)
        assertTrue(plan.pinAvaria)
    }
    @Test fun adminAndUsersCannotGainMasterOnlyItemsFromMenuReordering() {
        for(role in listOf("admin","user")){
            val plan=organizedDrawerPlan(access(role))
            val rows=plan.groups.flatMap{it.destinations}
            assertFalse(DrawerDestination.NEW_PRODUCTS in rows)
            assertFalse(DrawerDestination.MASTER in rows)
            assertEquals(role=="admin",DrawerDestination.ADMIN in rows)
            assertTrue(DrawerDestination.CAMPAIGNS in rows)
        }
    }
    @Test fun guestAndDeniedPermissionsNeverLeakRestrictedActions() {
        val guest=organizedDrawerPlan(access(signedIn=false))
        val rows=guest.groups.flatMap{it.destinations}
        assertFalse(guest.pinAvaria)
        for(item in listOf(DrawerDestination.MASTER,DrawerDestination.ADMIN,DrawerDestination.NEW_PRODUCTS,
            DrawerDestination.CAMPAIGNS,DrawerDestination.LOGOUT))assertFalse(item in rows)
        val denied=organizedDrawerPlan(access("user").copy(prices=false,promotions=false,campaigns=false,flyers=false,
            newProducts=false,training=false,stores=false,avaria=false))
        assertEquals(listOf(DrawerDestination.CATEGORIES,DrawerDestination.SETTINGS,DrawerDestination.ABOUT,
            DrawerDestination.VERSION,DrawerDestination.LOGOUT),denied.groups.flatMap{it.destinations})
        assertFalse(denied.pinAvaria)
    }
    @Test fun normalThemesKeepOnlyExistingCategoryAndTrainingIcons() {
        for(destination in DrawerDestination.entries) {
            assertEquals(destination in listOf(DrawerDestination.CATEGORIES,DrawerDestination.TRAINING),
                organizedDrawerShowsIcon(destination,false,false))
            assertTrue(organizedDrawerShowsIcon(destination,true,false))
            assertTrue(organizedDrawerShowsIcon(destination,false,true))
        }
    }
}
