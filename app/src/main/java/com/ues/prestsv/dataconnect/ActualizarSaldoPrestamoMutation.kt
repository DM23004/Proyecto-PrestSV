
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



public interface ActualizarSaldoPrestamoMutation :
    com.google.firebase.dataconnect.generated.GeneratedMutation<
      PrestsvConnector,
      ActualizarSaldoPrestamoMutation.Data,
      ActualizarSaldoPrestamoMutation.Variables
    >
{
  
    @kotlinx.serialization.Serializable
  public data class Variables(
  
    val id: @kotlinx.serialization.Serializable(with = com.google.firebase.dataconnect.serializers.UUIDSerializer::class) java.util.UUID,
  
    val saldoPendiente: Double,
  
    val cuotasPagadas: Int,
  
    val estado: String,
  
  ) {
    
    
  }
  

  
    @kotlinx.serialization.Serializable
  public data class Data(
  
    val prestamo_update: PrestamoKey?,
  
  ) {
    
    
  }
  

  public companion object {
    public val operationName: String = "ActualizarSaldoPrestamo"

    public val dataDeserializer: kotlinx.serialization.DeserializationStrategy<Data> =
      kotlinx.serialization.serializer()

    public val variablesSerializer: kotlinx.serialization.SerializationStrategy<Variables> =
      kotlinx.serialization.serializer()
  }
}

public fun ActualizarSaldoPrestamoMutation.ref(
  
    id: java.util.UUID,saldoPendiente: Double,cuotasPagadas: Int,estado: String,

  
  
): com.google.firebase.dataconnect.MutationRef<
    ActualizarSaldoPrestamoMutation.Data,
    ActualizarSaldoPrestamoMutation.Variables
  > =
  ref(
    
      ActualizarSaldoPrestamoMutation.Variables(
        id=id,saldoPendiente=saldoPendiente,cuotasPagadas=cuotasPagadas,estado=estado,
  
      )
    
  )

public suspend fun ActualizarSaldoPrestamoMutation.execute(

  
    
      id: java.util.UUID,saldoPendiente: Double,cuotasPagadas: Int,estado: String,

  

  ): com.google.firebase.dataconnect.MutationResult<
    ActualizarSaldoPrestamoMutation.Data,
    ActualizarSaldoPrestamoMutation.Variables
  > =
  ref(
    
      id=id,saldoPendiente=saldoPendiente,cuotasPagadas=cuotasPagadas,estado=estado,
  
    
  ).execute()


