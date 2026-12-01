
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


public interface GetPrestamosDashboardQuery :
    com.google.firebase.dataconnect.generated.GeneratedQuery<
      PrestsvConnector,
      GetPrestamosDashboardQuery.Data,
      GetPrestamosDashboardQuery.Variables
    >
{
  
    @kotlinx.serialization.Serializable
  public data class Variables(
  
    val adminId: @kotlinx.serialization.Serializable(with = com.google.firebase.dataconnect.serializers.UUIDSerializer::class) java.util.UUID,
  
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
  
    val cliente: Cliente,
  
  ) {
    
      
        @kotlinx.serialization.Serializable
  public data class Cliente(
  
    val id: @kotlinx.serialization.Serializable(with = com.google.firebase.dataconnect.serializers.UUIDSerializer::class) java.util.UUID,
  
    val nombreCompleto: String,
  
    val dui: String,
  
    val telefono: String,
  
  ) {
    
    
  }
      
    
    
  }
      
    
    
  }
  

  public companion object {
    public val operationName: String = "GetPrestamosDashboard"

    public val dataDeserializer: kotlinx.serialization.DeserializationStrategy<Data> =
      kotlinx.serialization.serializer()

    public val variablesSerializer: kotlinx.serialization.SerializationStrategy<Variables> =
      kotlinx.serialization.serializer()
  }
}

public fun GetPrestamosDashboardQuery.ref(
  
    adminId: java.util.UUID,

  
  
): com.google.firebase.dataconnect.QueryRef<
    GetPrestamosDashboardQuery.Data,
    GetPrestamosDashboardQuery.Variables
  > =
  ref(
    
      GetPrestamosDashboardQuery.Variables(
        adminId=adminId,
  
      )
    
  )

public suspend fun GetPrestamosDashboardQuery.execute(

  
    
      adminId: java.util.UUID,

  

  ): com.google.firebase.dataconnect.QueryResult<
    GetPrestamosDashboardQuery.Data,
    GetPrestamosDashboardQuery.Variables
  > =
  ref(
    
      adminId=adminId,
  
    
  ).execute()


  public fun GetPrestamosDashboardQuery.flow(
    
      adminId: java.util.UUID,

  
    
    ): kotlinx.coroutines.flow.Flow<GetPrestamosDashboardQuery.Data> =
    ref(
        
          adminId=adminId,
  
        
      ).subscribe()
      .flow
      ._flow_map { querySubscriptionResult -> querySubscriptionResult.result.getOrNull() }
      ._flow_filterNotNull()
      ._flow_map { it.data }

