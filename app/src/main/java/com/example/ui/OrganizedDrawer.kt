package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalExpressiveGlassStyle
import com.example.ui.theme.LocalExpressiveStyle
import com.example.ui.theme.LocalFocoTheme
import com.example.ui.theme.LocalGlassSoftStyle
import com.example.ui.theme.LocalMulticolorTheme
import com.example.ui.theme.LocalNrdDarkMode
import com.example.ui.theme.multicolorDynamicFill
import java.util.Locale

@Composable
internal fun OrganizedDrawerSection(title:String, index:Int) {
    val colors=MaterialTheme.colorScheme
    val foco=LocalFocoTheme.current
    val expressive=LocalExpressiveStyle.current.enabled
    val multi=LocalMulticolorTheme.current
    val accent=if(multi)multicolorDynamicFill(index).first else colors.primary
    Column(Modifier.fillMaxWidth().padding(top=8.dp,bottom=5.dp)) {
        if(foco)HorizontalDivider(color=colors.outlineVariant)
        Row(Modifier.fillMaxWidth().padding(top=8.dp,bottom=2.dp,start=6.dp),verticalAlignment=Alignment.CenterVertically) {
            if(expressive||multi) {
                Surface(Modifier.width(4.dp).height(18.dp),shape=RoundedCornerShape(3.dp),color=accent){}
                Spacer(Modifier.width(8.dp))
            }
            Text(title.uppercase(Locale.forLanguageTag("pt-BR")),style=MaterialTheme.typography.labelLarge,
                fontWeight=FontWeight.Bold,color=colors.onSurfaceVariant,modifier=Modifier.semantics{heading()})
        }
    }
}

private fun drawerIcon(destination:DrawerDestination):ImageVector=when(destination) {
    DrawerDestination.PRICES->Icons.Default.Search
    DrawerDestination.PROMOTIONS->Icons.Default.LocalOffer
    DrawerDestination.CAMPAIGNS->Icons.Default.DateRange
    DrawerDestination.FLYERS->Icons.Default.MenuBook
    DrawerDestination.NEW_PRODUCTS->Icons.Default.Inventory
    DrawerDestination.CATEGORIES->Icons.Default.Category
    DrawerDestination.TRAINING->Icons.Default.School
    DrawerDestination.STORES->Icons.Default.LocationOn
    DrawerDestination.MASTER,DrawerDestination.ADMIN->Icons.Default.AdminPanelSettings
    DrawerDestination.SETTINGS->Icons.Default.Settings
    DrawerDestination.ABOUT,DrawerDestination.VERSION->Icons.Default.Info
    DrawerDestination.LOGOUT->Icons.AutoMirrored.Filled.ExitToApp
}

private fun drawerExpressiveAccent(destination:DrawerDestination):Color=when(destination) {
    DrawerDestination.PRICES, DrawerDestination.SETTINGS, DrawerDestination.ABOUT->Color(0xFF1565C0)
    DrawerDestination.PROMOTIONS, DrawerDestination.LOGOUT->Color(0xFFC62828)
    DrawerDestination.CAMPAIGNS->Color(0xFF00796B)
    DrawerDestination.FLYERS, DrawerDestination.STORES->Color(0xFF176B37)
    DrawerDestination.NEW_PRODUCTS, DrawerDestination.MASTER, DrawerDestination.ADMIN->Color(0xFF6334BA)
    DrawerDestination.CATEGORIES->Color(0xFFB81F56)
    DrawerDestination.TRAINING->Color(0xFFB85D00)
    DrawerDestination.VERSION->Color(0xFF1565C0)
}

@Composable
internal fun OrganizedDrawerRow(destination:DrawerDestination,onClick:()->Unit,expanded:Boolean?=null) {
    val colors=MaterialTheme.colorScheme
    val foco=LocalFocoTheme.current
    val expressive=LocalExpressiveStyle.current.enabled
    val expressiveGlass=LocalExpressiveGlassStyle.current
    val soft=LocalGlassSoftStyle.current
    val multi=LocalMulticolorTheme.current
    val dark=LocalNrdDarkMode.current
    val emphasized=destination==DrawerDestination.PRICES
    val showIcon=organizedDrawerShowsIcon(destination,foco,expressive)
    val accent=if(multi)multicolorDynamicFill(destination.colorIndex).first else colors.primary
    val accentTile=if(expressive)drawerExpressiveAccent(destination) else colors.primary
    val fill=when {
        emphasized->colors.primary
        foco->Color.Transparent
        expressive->colors.surfaceContainerLow
        soft.enabled->colors.surfaceContainerLow
        else->lerp(colors.surface.copy(alpha=1f),accent.copy(alpha=1f),if(dark)0.12f else 0.09f)
    }
    val textColor=if(emphasized)colors.onPrimary else colors.onSurface
    val shape=RoundedCornerShape(if(expressive)16.dp else 12.dp)
    Surface(onClick=onClick,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=shape,
        color=fill,contentColor=textColor,border=if(expressiveGlass.enabled&&!emphasized)
            BorderStroke(1.dp,expressiveGlass.borderColor.copy(alpha=0.55f)) else null) {
        Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=7.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            if(showIcon) {
                if(expressive){
                    Surface(Modifier.size(34.dp),shape=RoundedCornerShape(10.dp),
                        color=lerp(colors.surface.copy(alpha=1f),accentTile,if(dark)0.26f else 0.14f)) {
                        Box(contentAlignment=Alignment.Center){Icon(drawerIcon(destination),null,tint=if(dark)lerp(accentTile,Color.White,0.35f)else accentTile,modifier=Modifier.size(21.dp))}
                    }
                }else Icon(drawerIcon(destination),null,tint=if(emphasized)colors.onPrimary else colors.onSurface,modifier=Modifier.size(22.dp))
            }
            Text(destination.label,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium,
                fontWeight=if(expressive||emphasized)FontWeight.Bold else FontWeight.SemiBold,
                textAlign=TextAlign.Start)
            if(expanded!=null)Icon(if(expanded)Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription=if(expanded)"Recolher categorias" else "Expandir categorias",tint=textColor,modifier=Modifier.size(20.dp))
            else if(expressive)Icon(Icons.Default.ChevronRight,null,tint=if(emphasized)colors.onPrimary else colors.primary,modifier=Modifier.size(20.dp))
        }
    }
}

@Composable
internal fun OrganizedDrawerProfile(role:String,canOpen:Boolean,userName:String?,photoModel:Any?,avatarId:Int=0,onChooseAvatar:(()->Unit)?=null,onPhotoClick:(()->Unit)?,onClick:()->Unit) {
    val colors=MaterialTheme.colorScheme
    val expressive=LocalExpressiveStyle.current.enabled
    val foco=LocalFocoTheme.current
    val label=if(canOpen)"Meu Perfil" else "Minha conta"
    val roleLabel=when(role){"mestre"->"MESTRE";"admin"->"ADMINISTRADOR";else->"USUÁRIO"}
    val shape=RoundedCornerShape(if(expressive)20.dp else 14.dp)
    val content: @Composable ()->Unit={
        Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            if(onChooseAvatar != null) {
                ProfileAvatarCircle(
                    avatarId = avatarId, officialPhoto = photoModel, size = 48.dp,
                    onClick = onChooseAvatar
                )
            } else if(expressive||foco){
                NossaGenteProfileAvatar(photoModel=photoModel,size=48.dp,iconSize=26.dp,shape=CircleShape,
                    backgroundColor=colors.primaryContainer,iconTint=colors.onPrimaryContainer,onPhotoClick=onPhotoClick)
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text(label,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                userName?.takeIf{it.isNotBlank()}?.let{Text(it,style=MaterialTheme.typography.bodySmall,maxLines=1)}
                Surface(shape=RoundedCornerShape(10.dp),color=colors.primaryContainer,contentColor=colors.onPrimaryContainer){
                    Text(roleLabel,Modifier.padding(horizontal=9.dp,vertical=4.dp),style=MaterialTheme.typography.labelSmall,fontWeight=FontWeight.Bold)
                }
            }
            if(canOpen&&(expressive||foco))Icon(Icons.Default.ChevronRight,null,tint=colors.primary)
        }
    }
    if(canOpen)Surface(onClick=onClick,modifier=Modifier.fillMaxWidth(),shape=shape,color=if(expressive)colors.surfaceContainerLow else colors.surface,content=content)
    else Surface(modifier=Modifier.fillMaxWidth(),shape=shape,color=colors.surface,content=content)
}

@Composable
internal fun OrganizedDrawerVersion(updateAvailable:Boolean,onGoToAbout:()->Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=5.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
        Text("Versão instalada: v${com.example.BuildConfig.VERSION_NAME}",style=MaterialTheme.typography.bodySmall,
            color=MaterialTheme.colorScheme.onSurfaceVariant)
        if(updateAvailable)Button(onClick=onGoToAbout,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=RoundedCornerShape(12.dp)){
            Text("Existe Atualização",fontWeight=FontWeight.Bold)
        }
    }
}
