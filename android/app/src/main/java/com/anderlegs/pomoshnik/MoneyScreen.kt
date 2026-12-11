@file:OptIn(ExperimentalFoundationApi::class)

package com.anderlegs.pomoshnik

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

@Composable
fun MoneyScreen() {
    val d by Store.data.collectAsState()
    var month by remember { mutableStateOf(LocalDate.now().withDayOfMonth(1)) }
    var income by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Еда") }
    var note by remember { mutableStateOf("") }
    var catMenu by remember { mutableStateOf(false) }
    val cur = d.currency
    val (inc, out) = d.monthTotals(month)
    val list = d.monthTxs(month).sortedByDescending { it.date }
    val cats = list.filter { !it.income }.groupBy { it.category }.mapValues { e -> e.value.sumOf { it.amount } }.toList().sortedByDescending { it.second }
    val text = primaryText()

    Column(Modifier.fillMaxSize()) {
        LargeTitle("Деньги") {
            IconButton(onClick = { ChatEngine.ask("Проанализируй мои доходы и расходы за этот месяц и дай советы, где сэкономить и как быстрее прийти к финансовым целям.") }) {
                Icon(Icons.Outlined.AutoAwesome, "Совет ИИ", tint = accent())
            }
        }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.Rounded.ChevronLeft, null, tint = text) }
                    Text(month.monthYear(), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = text, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    IconButton(onClick = { month = month.plusMonths(1) }) { Icon(Icons.Rounded.ChevronRight, null, tint = text) }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Доходы", formatMoney(inc, cur), GreenC, Modifier.weight(1f))
                    StatTile("Расходы", formatMoney(out, cur), RedC, Modifier.weight(1f))
                }
            }
            item { StatTile("Остаток за месяц", formatMoney(inc - out, cur), if (inc - out >= 0) accent() else RedC, Modifier.fillMaxWidth()) }
            item {
                Column(Modifier.fillMaxWidth().card(16), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Segmented(listOf("Расход", "Доход"), if (income) 1 else 0, {
                        income = it == 1; category = if (income) MoneyCats.income[0] else MoneyCats.expense[0]
                    }, Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.foundation.text.BasicTextField(
                            amount, { v -> amount = v.filter { it.isDigit() || it == '.' || it == ',' } }, Modifier.weight(1f),
                            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            textStyle = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = text), cursorBrush = SolidColor(accent()),
                            decorationBox = { inner -> Box { if (amount.isEmpty()) Text("Сумма", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = subColor().copy(alpha = 0.6f)); inner() } },
                        )
                        Box {
                            IChip(category, accent(), Icons.Outlined.LocalOffer) { catMenu = true }
                            DropdownMenu(catMenu, { catMenu = false }) {
                                (if (income) MoneyCats.income else MoneyCats.expense).forEach { c ->
                                    DropdownMenuItem(text = { Text(c) }, onClick = { category = c; catMenu = false })
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = fill(0.08f))
                    FormField(note, { note = it }, "Комментарий")
                    val v = amount.replace(',', '.').toDoubleOrNull() ?: 0.0
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (v > 0) accent() else accent().copy(alpha = 0.4f))
                            .clickable(enabled = v > 0) {
                                val date = if (month == LocalDate.now().withDayOfMonth(1)) LocalDate.now() else month
                                Store.addTx(Tx(income = income, amount = v, category = category, note = note.trim(), date = date.toString()))
                                amount = ""; note = ""
                            }.padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("Записать", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
            if (cats.isNotEmpty()) item {
                Column(Modifier.fillMaxWidth().card(16), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SmallCaps("РАСХОДЫ ПО КАТЕГОРИЯМ")
                    val max = cats.first().second
                    cats.forEach { (c, v) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(c, fontSize = 12.sp, color = subColor(), modifier = Modifier.width(92.dp), maxLines = 1)
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.fillMaxWidth((v / max).toFloat().coerceIn(0.03f, 0.7f)).height(22.dp).clip(RoundedCornerShape(6.dp))
                                    .background(Brush.horizontalGradient(listOf(RedC.copy(alpha = 0.75f), RedC))))
                                Text(" " + formatMoney(v, cur), fontSize = 11.sp, color = subColor(), maxLines = 1)
                            }
                        }
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().card(16)) {
                    SmallCaps("ОПЕРАЦИИ", Modifier.padding(bottom = 8.dp))
                    if (list.isEmpty()) Text("Нет операций в этом месяце", fontSize = 15.sp, color = subColor(), modifier = Modifier.padding(vertical = 8.dp))
                    list.forEach { t ->
                        var menu by remember(t.id) { mutableStateOf(false) }
                        Box {
                            Row(Modifier.fillMaxWidth().combinedClickable(onClick = {}, onLongClick = { menu = true }).padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(t.category, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = text)
                                    Text((if (t.note.isEmpty()) "" else t.note + " · ") + t.date.toDate().dayMonth(), fontSize = 12.sp, color = subColor())
                                }
                                Text((if (t.income) "+" else "−") + formatMoney(t.amount, cur), fontSize = 15.sp, fontWeight = FontWeight.Bold,
                                    color = if (t.income) GreenC else RedC)
                            }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem(text = { Text("Удалить", color = RedC) }, onClick = { menu = false; Store.deleteTx(t.id) })
                            }
                        }
                        HorizontalDivider(color = fill(0.08f))
                    }
                }
            }
        }
    }
}
