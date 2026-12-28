# Bigger Stacks 2026.06.17 の修正版（fix1）

元: https://modrinth.com/mod/biggerstacks （PORTB 作、GNU LGPL v3）の `biggerstacks-1.20.1-2026.06.17-all.jar`

変更は jar 内の `transformers/sophisticated_core.xml` の 1 行だけ。

```diff
-        <method name="canSmelt" transformer="replace64"/>
+        <method name="canSmelt" transformer="replace64" desc="(Lnet/minecraft/world/item/ItemStack;)Z"/>
```

Sophisticated Core 1.5.33 の `CookingLogic` には `canSmelt` が 2 つあり、名前だけの指定だと
`Multiple methods matched for canSmelt` で読み込みに失敗する。バックパックにかまど系アップグレードを
入れるとエラーになり、そのバックパックを持つプレイヤーはログインできなくなる。

公式で直ったら `modpack.json` を Modrinth の URL に戻し、この修正版を消す。
