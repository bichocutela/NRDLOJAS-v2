package com.example.data.acp

import java.math.BigDecimal
import java.math.RoundingMode

internal enum class AcpSearchDiscountOrder(val label:String) {
    DEFAULT("Ordem original"), HIGHEST("Maior desconto"), LOWEST("Menor desconto")
}

/** Compare only actual prices with a verified positive reference. Cashback is
 * not a cash discount; second-unit labels without a comparable price are not
 * equivalent to a direct discount. Non-discounted/unknown products stay last. */
internal fun AcpOffer.comparableDiscountPercent():BigDecimal? {
    if(family !in setOf(AcpOfferFamily.DE_POR,AcpOfferFamily.CLUB,AcpOfferFamily.WHOLESALE,AcpOfferFamily.TAKE_PAY))return null
    val reference=referencePrice?:return null
    val current=price?:return null
    if(current<=BigDecimal.ZERO||reference<=current)return null
    return reference.subtract(current).multiply(BigDecimal(100)).divide(reference,6,RoundingMode.HALF_UP)
}
internal fun List<AcpProduct>.orderedByDiscount(
    order:AcpSearchDiscountOrder,additional:Map<String,List<AcpOffer>> = emptyMap(),
    savedValidity:(AcpProduct,AcpOfferFamily)->AcpOfferValidity?={_,_->null},
    nowMillis:Long=System.currentTimeMillis()
):List<AcpProduct> {
    if(order==AcpSearchDiscountOrder.DEFAULT)return this
    val ranked=map { product->
        val percent=product.visibleOffers(additional[product.id].orEmpty(),{ savedValidity(product,it) },nowMillis)
            .mapNotNull { it.comparableDiscountPercent() }.maxOrNull()
        product to percent
    }
    val comparator=Comparator<Pair<AcpProduct,BigDecimal?>> { left,right->
        val a=left.second;val b=right.second
        when{
            a==null&&b==null->0
            a==null->1
            b==null->-1
            order==AcpSearchDiscountOrder.HIGHEST->b.compareTo(a)
            else->a.compareTo(b)
        }
    }
    return ranked.sortedWith(comparator).map { it.first }
}
