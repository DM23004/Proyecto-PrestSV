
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


public interface GetClienteByIdQuery :
    com.google.firebase.dataconnect.generated.GeneratedQuery<
      PrestsvConnector,
      GetClienteByIdQuery.Data,
      GetClienteByIdQuery.Variables
    >
{
  
    @kotlinx.serialization.Serializable
  public data class Variables(
  
    val clienteId: @kotlinx.serialization.Serializable(with = com.google.firebase.dataconnect.serializers.UUIDSerializer::class) java.util.UUID,
  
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
    public val operationName: String = "GetClienteById"

    public val dataDeserializer: kotlinx.serialization.DeserializationStrategy<Data> =
      kotlinx.serialization.serializer()

    public val variablesSerializer: kotlinx.serialization.SerializationStrategy<Variables> =
      kotlinx.serialization.serializer()
  }
}

public fun GetClienteByIdQuery.ref(
  
    clienteId: java.util.UUID,

  
  
): com.google.firebase.dataconnect.QueryRef<
    GetClienteByIdQuery.Data,
    GetClienteByIdQuery.Variables
  > =
  ref(
    
      GetClienteByIdQuery.Variables(
        clienteId=clienteId,
  
      )
    
  )

public suspend fun GetClienteByIdQuery.execute(

  
    
      clienteId: java.util.UUID,

  

  ): com.google.firebase.dataconnect.QueryResult<
    GetClienteByIdQuery.Data,
    GetClienteByIdQuery.Variables
  > =
  ref(
    
      clienteId=clienteId,
  
    
  ).execute()


  public fun GetClienteByIdQuery.flow(
    
      clienteId: java.util.UUID,

  
    
    ): kotlinx.coroutines.flow.Flow<GetClienteByIdQuery.Data> =
    ref(
        
          clienteId=clienteId,
  
        
      ).subscribe()
      .flow
      ._flow_map { querySubscriptionResult -> querySubscriptionResult.result.getOrNull() }
      ._flow_filterNotNull()
      ._flow_map { it.data }

