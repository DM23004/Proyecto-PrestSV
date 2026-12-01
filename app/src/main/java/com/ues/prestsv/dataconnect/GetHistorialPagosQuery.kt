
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


public interface GetHistorialPagosQuery :
    com.google.firebase.dataconnect.generated.GeneratedQuery<
      PrestsvConnector,
      GetHistorialPagosQuery.Data,
      GetHistorialPagosQuery.Variables
    >
{
  
    @kotlinx.serialization.Serializable
  public data class Variables(
  
    val prestamoId: @kotlinx.serialization.Serializable(with = com.google.firebase.dataconnect.serializers.UUIDSerializer::class) java.util.UUID,
  
  ) {
    
    
  }
  

  
    @kotlinx.serialization.Serializable
  public data class Data(
  
    val pagos: List<PagosItem>,
  
  ) {
    
      
        @kotlinx.serialization.Serializable
  public data class PagosItem(
  
    val id: @kotlinx.serialization.Serializable(with = com.google.firebase.dataconnect.serializers.UUIDSerializer::class) java.util.UUID,
  
    val montoPagado: Double,
  
    val cargoMoraPagado: Double?,
  
    val tipoPago: String,
  
    val fechaPago: @kotlinx.serialization.Serializable(with = com.google.firebase.dataconnect.serializers.TimestampSerializer::class) com.google.firebase.Timestamp,
  
  ) {
    
    
  }
      
    
    
  }
  

  public companion object {
    public val operationName: String = "GetHistorialPagos"

    public val dataDeserializer: kotlinx.serialization.DeserializationStrategy<Data> =
      kotlinx.serialization.serializer()

    public val variablesSerializer: kotlinx.serialization.SerializationStrategy<Variables> =
      kotlinx.serialization.serializer()
  }
}

public fun GetHistorialPagosQuery.ref(
  
    prestamoId: java.util.UUID,

  
  
): com.google.firebase.dataconnect.QueryRef<
    GetHistorialPagosQuery.Data,
    GetHistorialPagosQuery.Variables
  > =
  ref(
    
      GetHistorialPagosQuery.Variables(
        prestamoId=prestamoId,
  
      )
    
  )

public suspend fun GetHistorialPagosQuery.execute(

  
    
      prestamoId: java.util.UUID,

  

  ): com.google.firebase.dataconnect.QueryResult<
    GetHistorialPagosQuery.Data,
    GetHistorialPagosQuery.Variables
  > =
  ref(
    
      prestamoId=prestamoId,
  
    
  ).execute()


  public fun GetHistorialPagosQuery.flow(
    
      prestamoId: java.util.UUID,

  
    
    ): kotlinx.coroutines.flow.Flow<GetHistorialPagosQuery.Data> =
    ref(
        
          prestamoId=prestamoId,
  
        
      ).subscribe()
      .flow
      ._flow_map { querySubscriptionResult -> querySubscriptionResult.result.getOrNull() }
      ._flow_filterNotNull()
      ._flow_map { it.data }

