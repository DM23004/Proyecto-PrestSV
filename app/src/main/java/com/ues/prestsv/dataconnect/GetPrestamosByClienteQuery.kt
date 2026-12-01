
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


public interface GetPrestamosByClienteQuery :
    com.google.firebase.dataconnect.generated.GeneratedQuery<
      PrestsvConnector,
      GetPrestamosByClienteQuery.Data,
      GetPrestamosByClienteQuery.Variables
    >
{
  
    @kotlinx.serialization.Serializable
  public data class Variables(
  
    val clienteId: @kotlinx.serialization.Serializable(with = com.google.firebase.dataconnect.serializers.UUIDSerializer::class) java.util.UUID,
  
  ) {
    
    
  }
  

  
    @kotlinx.serialization.Serializable
  public data class Data(
  
    val prestamos: List<PrestamosItem>,
  
  ) {
    
      
        @kotlinx.serialization.Serializable
  public data class PrestamosItem(
  
    val id: @kotlinx.serialization.Serializable(with = com.google.firebase.dataconnect.serializers.UUIDSerializer::class) java.util.UUID,
  
    val montoPrestado: Double,
  
    val tasaInteres: Double,
  
    val montoTotal: Double,
  
    val saldoPendiente: Double,
  
    val plazoMeses: Int,
  
    val fechaInicio: @kotlinx.serialization.Serializable(with = com.google.firebase.dataconnect.serializers.TimestampSerializer::class) com.google.firebase.Timestamp,
  
    val diaPagoMensual: Int,
  
    val estado: String,
  
    val cuotasPagadas: Int?,
  
    val cargoMoraFijo: Double?,
  
  ) {
    
    
  }
      
    
    
  }
  

  public companion object {
    public val operationName: String = "GetPrestamosByCliente"

    public val dataDeserializer: kotlinx.serialization.DeserializationStrategy<Data> =
      kotlinx.serialization.serializer()

    public val variablesSerializer: kotlinx.serialization.SerializationStrategy<Variables> =
      kotlinx.serialization.serializer()
  }
}

public fun GetPrestamosByClienteQuery.ref(
  
    clienteId: java.util.UUID,

  
  
): com.google.firebase.dataconnect.QueryRef<
    GetPrestamosByClienteQuery.Data,
    GetPrestamosByClienteQuery.Variables
  > =
  ref(
    
      GetPrestamosByClienteQuery.Variables(
        clienteId=clienteId,
  
      )
    
  )

public suspend fun GetPrestamosByClienteQuery.execute(

  
    
      clienteId: java.util.UUID,

  

  ): com.google.firebase.dataconnect.QueryResult<
    GetPrestamosByClienteQuery.Data,
    GetPrestamosByClienteQuery.Variables
  > =
  ref(
    
      clienteId=clienteId,
  
    
  ).execute()


  public fun GetPrestamosByClienteQuery.flow(
    
      clienteId: java.util.UUID,

  
    
    ): kotlinx.coroutines.flow.Flow<GetPrestamosByClienteQuery.Data> =
    ref(
        
          clienteId=clienteId,
  
        
      ).subscribe()
      .flow
      ._flow_map { querySubscriptionResult -> querySubscriptionResult.result.getOrNull() }
      ._flow_filterNotNull()
      ._flow_map { it.data }

