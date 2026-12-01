
@file:Suppress(
  "KotlinRedundantDiagnosticSuppress",
  "PropertyName",
  "MayBeConstant",
  "RedundantVisibilityModifier",
  "RedundantCompanionReference",
  "RemoveEmptyClassBody",
  "SpellCheckingInspection",
  "unused",
)

package com.ues.prestsv.dataconnect


import kotlinx.coroutines.flow.filterNotNull as _flow_filterNotNull
import kotlinx.coroutines.flow.map as _flow_map


public interface GetClientesByAdminQuery :
    com.google.firebase.dataconnect.generated.GeneratedQuery<
      PrestsvConnector,
      GetClientesByAdminQuery.Data,
      GetClientesByAdminQuery.Variables
    >
{
  
    @kotlinx.serialization.Serializable
  public data class Variables(
  
    val adminId: @kotlinx.serialization.Serializable(with = com.google.firebase.dataconnect.serializers.UUIDSerializer::class) java.util.UUID,
  
  ) {
    
    
  }
  

  
    @kotlinx.serialization.Serializable
  public data class Data(
  
    val clientes: List<ClientesItem>,
  
  ) {
    
      
        @kotlinx.serialization.Serializable
  public data class ClientesItem(
  
    val id: @kotlinx.serialization.Serializable(with = com.google.firebase.dataconnect.serializers.UUIDSerializer::class) java.util.UUID,
  
    val nombreCompleto: String,
  
    val dui: String,
  
    val telefono: String,
  
    val direccion: String?,
  
    val estadoGeneral: String,
  
  ) {
    
    
  }
      
    
    
  }
  

  public companion object {
    public val operationName: String = "GetClientesByAdmin"

    public val dataDeserializer: kotlinx.serialization.DeserializationStrategy<Data> =
      kotlinx.serialization.serializer()

    public val variablesSerializer: kotlinx.serialization.SerializationStrategy<Variables> =
      kotlinx.serialization.serializer()
  }
}

public fun GetClientesByAdminQuery.ref(
  
    adminId: java.util.UUID,

  
  
): com.google.firebase.dataconnect.QueryRef<
    GetClientesByAdminQuery.Data,
    GetClientesByAdminQuery.Variables
  > =
  ref(
    
      GetClientesByAdminQuery.Variables(
        adminId=adminId,
  
      )
    
  )

public suspend fun GetClientesByAdminQuery.execute(

  
    
      adminId: java.util.UUID,

  

  ): com.google.firebase.dataconnect.QueryResult<
    GetClientesByAdminQuery.Data,
    GetClientesByAdminQuery.Variables
  > =
  ref(
    
      adminId=adminId,
  
    
  ).execute()


  public fun GetClientesByAdminQuery.flow(
    
      adminId: java.util.UUID,

  
    
    ): kotlinx.coroutines.flow.Flow<GetClientesByAdminQuery.Data> =
    ref(
        
          adminId=adminId,
  
        
      ).subscribe()
      .flow
      ._flow_map { querySubscriptionResult -> querySubscriptionResult.result.getOrNull() }
      ._flow_filterNotNull()
      ._flow_map { it.data }

