package com.example.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.UserPreferences
import com.example.data.acp.*
import com.example.util.NewProductNotifications
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NewProductsScreen(ownerUid:String,mayAccess:()->Boolean,initialKind:ProductEventKind,onBack:()->Unit) {
    val context=LocalContext.current
    val access by rememberUpdatedState(mayAccess)
    val auth=remember{FirebaseAuth.getInstance()}
    val client=remember(ownerUid){AcpGatewayClient(tokenProvider={
        auth.currentUser?.takeIf{it.uid==ownerUid&&access()&&exactMasterCampaignUid(it.email,it.uid)==ownerUid}
            ?.getIdToken(false)?.await()?.token?:throw AcpUnauthorized()
    },deviceTokenProvider={null})}
    var kind by remember(ownerUid,initialKind){mutableStateOf(initialKind)}
    var days by remember(ownerUid){mutableIntStateOf(7)}
    var page by remember(ownerUid){mutableIntStateOf(0)}
    var generation by remember(ownerUid){mutableIntStateOf(0)}
    var data by remember(ownerUid){mutableStateOf<NewProductsPage?>(null)}
    var loading by remember(ownerUid){mutableStateOf(true)}
    var error by remember(ownerUid){mutableStateOf<String?>(null)}
    var detail by remember(ownerUid){mutableStateOf<NewCatalogProduct?>(null)}
    val scroll=rememberLazyListState()
    LaunchedEffect(ownerUid,kind,days,page,generation) {
        if(!access())return@LaunchedEffect
        loading=true;error=null;detail=null;data=null
        try {
            val result=NewProductsPage.parse(client.newProducts(kind,days,page))
            if(access()&&result.kind==kind&&result.page==page)data=result
        } catch(cancelled:CancellationException){throw cancelled}
        catch(_:AcpUnauthorized){error="Acesso exclusivo do Mestre. Faça login novamente."}
        catch(_:Exception){error="Não foi possível consultar os cadastros agora. Tente recarregar."}
        finally {loading=false}
        scroll.scrollToItem(0)
    }
    if(!mayAccess())return
    Scaffold(topBar={TopAppBar(title={Text("Produtos Novos")},navigationIcon={IconButton(onClick=onBack){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Voltar")}},
        actions={NewProductsBell(ownerUid,mayAccess)})}) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("Catálogo da rede • consulta Nordestão 12",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
            Text("As datas são registradas no ACPtech; não comprovam recebimento físico na loja.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                ProductEventKind.entries.forEach{value->FilterChip(selected=kind==value,onClick={kind=value;page=0},label={Text(value.label)})}
            }
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                listOf(7,30).forEach{value->FilterChip(selected=days==value,onClick={days=value;page=0},label={Text("$value dias")})}
                Spacer(Modifier.weight(1f))
                OutlinedButton(onClick={page=0;generation++},enabled=!loading){Text("Recarregar")}
            }
            if(kind==ProductEventKind.UPDATED)Text("Atualizações registradas pelo sistema, incluindo sincronizações. Não indicam necessariamente uma alteração de descrição.",style=MaterialTheme.typography.bodySmall)
            if(kind==ProductEventKind.REMOVED)Text("Exclusões registradas no catálogo, não comprovam falta de estoque.",style=MaterialTheme.typography.bodySmall)
            if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(it,color=MaterialTheme.colorScheme.error);OutlinedButton(onClick={page=0;generation++}){Text("Tentar novamente")} }
            val result=data
            if(result!=null) {
                Text("${result.total} registros • mais recentes primeiro",style=MaterialTheme.typography.labelLarge)
                Text("Consulta: ${newProductDate(result.checkedAt)}",style=MaterialTheme.typography.bodySmall)
                if(!result.aliasesComplete)Text("Códigos de barras adicionais indisponíveis nesta consulta.",style=MaterialTheme.typography.bodySmall)
                if(result.items.isEmpty()) { Text("Nenhum registro encontrado neste período.",Modifier.padding(top=12.dp)) }
                LazyColumn(Modifier.weight(1f),state=scroll,verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(bottom=8.dp)) {
                    items(result.items,key={it.id}) { item ->
                        OutlinedCard(Modifier.fillMaxWidth().clickable{detail=item}) {
                            Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                CampaignProductPhoto(item.barcodes.firstOrNull(),Modifier.size(76.dp),item.code,item.imageUrl)
                                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                    Surface(color=MaterialTheme.colorScheme.primaryContainer,shape=MaterialTheme.shapes.small) {
                                        Text(when(kind){ProductEventKind.NEW->"Novo cadastro";ProductEventKind.UPDATED->"Atualizado";ProductEventKind.REMOVED->"Excluído"},
                                            Modifier.padding(horizontal=8.dp,vertical=4.dp),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onPrimaryContainer,fontWeight=FontWeight.Bold)
                                    }
                                    Text(item.name,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleMedium)
                                    Text("Cód. interno: ${item.code?:"Não informado"}",style=MaterialTheme.typography.bodySmall)
                                    Text(newProductDate(item.eventAt),color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.SemiBold)
                                    Text("Toque para ver detalhes",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                    TextButton(onClick={page--},enabled=page>0&&!loading){Text("Anterior")}
                    Text("Página ${result.page+1} de ${maxOf(1,(result.total+result.pageSize-1)/result.pageSize)}",style=MaterialTheme.typography.labelMedium)
                    TextButton(onClick={page++},enabled=(result.page+1)*result.pageSize<result.total&&page<250&&!loading){Text("Próxima")}
                }
            }
        }
    }
    detail?.takeIf{mayAccess()}?.let{item->
        AlertDialog(onDismissRequest={detail=null},title={Text("Detalhes do produto")},
            text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){CampaignProductPhoto(item.barcodes.firstOrNull(),Modifier.size(190.dp),item.code,item.imageUrl)}
                SelectionContainer {
                    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        Text(item.name,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
                        Text("Código interno: ${item.code?:"Não informado"}")
                        Text("Código(s) EAN: ${item.barcodes.joinToString("\n").ifBlank{"Não informado"}}")
                        item.packagingLabel?.let{Text(it)}
                        HorizontalDivider()
                        Text("Histórico do cadastro",fontWeight=FontWeight.Bold)
                        TimelineLabel("Criação",item.createdAt)
                        TimelineLabel("Última atualização",item.updatedAt)
                        TimelineLabel("Exclusão",item.deletedAt,if(item.deletedAt==null)"Sem exclusão registrada" else null)
                        Text("Fonte: catálogo ACPtech • horário de Natal",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }},confirmButton={TextButton(onClick={detail=null}){Text("Fechar")}})
    }
}

@Composable
private fun TimelineLabel(label:String,whenMillis:Long?,fallback:String?=null) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Text("●",color=if(whenMillis==null)MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(10.dp))
        Column{Text(label,style=MaterialTheme.typography.labelLarge,fontWeight=FontWeight.Bold);Text(fallback?:newProductDate(whenMillis),style=MaterialTheme.typography.bodyMedium)}
    }
}

@Composable
private fun NewProductsBell(uid:String,mayAccess:()->Boolean) {
    val context=LocalContext.current;val scope=rememberCoroutineScope()
    var saved by remember(uid){mutableStateOf(NewProductNotifications.selected(context,uid))}
    var chosen by remember(uid){mutableStateOf(saved)}
    var open by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf<String?>(null)}
    var saving by remember{mutableStateOf(false)}
    fun save(){
        scope.launch{
            saving=true;error=null
            try {
                if(!mayAccess()){error="Acesso exclusivo do Mestre.";return@launch}
                if(chosen.isNotEmpty()&&!UserPreferences(context).notificationsEnabled.first()){error="Ative as notificações gerais do NRD.";return@launch}
                if(chosen.isNotEmpty()&&!NewProductNotifications.systemEnabled(context)){error="Permita notificações nas configurações do Android.";return@launch}
                withContext(Dispatchers.IO){NewProductNotifications.setSelected(context,uid,chosen)}
                saved=chosen;open=false
            }catch(cancelled:CancellationException){throw cancelled}
            catch(_:Exception){error="Não foi possível salvar os avisos."}
            finally{saving=false}
        }
    }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->if(granted)save()else error="Permissão de notificação não concedida."}
    IconButton(onClick={saved=NewProductNotifications.selected(context,uid);chosen=saved;error=null;open=true}){
        Icon(if(saved.isEmpty())Icons.Default.NotificationsNone else Icons.Default.Notifications,contentDescription="Escolher Notificações")
    }
    if(open)AlertDialog(onDismissRequest={if(!saving)open=false},title={Text("Escolher Notificações")},text={
        Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text("Receba um resumo por tipo na próxima verificação diária, apenas para o Mestre.",style=MaterialTheme.typography.bodySmall)
            ProductEventKind.entries.forEach{kind->
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Text(kind.notice,Modifier.weight(1f));Switch(checked=kind in chosen,onCheckedChange={checked->chosen=if(checked)chosen+kind else chosen-kind},enabled=!saving)
                }
            }
            error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
        }
    },confirmButton={TextButton(onClick={
        if(chosen.isNotEmpty()&&Build.VERSION.SDK_INT>=33&&androidx.core.content.ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        else save()
    },enabled=!saving){Text("Salvar")}},dismissButton={TextButton(onClick={open=false},enabled=!saving){Text("Cancelar")}})
}
