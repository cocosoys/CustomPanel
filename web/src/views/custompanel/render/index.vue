<template>
  <div class="app-container">
    <div v-loading="loading">
      <!-- 页面头 -->
      <div v-if="schema.page" class="render-header">
        <el-button icon="el-icon-back" size="mini" @click="goBack">返回</el-button>
        <h2 class="render-title">
          {{ schema.page.pageName }}
          <el-tag v-if="schema.page.storeMode" :type="modeTag(schema.page.storeMode)" size="mini">
            {{ modeLabel(schema.page.storeMode) }}
          </el-tag>
        </h2>
        <div class="render-meta">
          <span v-if="schema.page.pageKey">标识：{{ schema.page.pageKey }}</span>
          <span v-if="schema.page.entityName">｜ 实体：{{ schema.page.entityName }}</span>
          <span v-if="schema.page.remark">｜ {{ schema.page.remark }}</span>
        </div>
        <!-- 动作按钮区：confirm=1 的动作用警示色，其余主色 -->
        <div v-if="schema.actions && schema.actions.length" class="render-actions">
          <el-button v-for="a in schema.actions" :key="a.actionId" size="small"
                     :type="a.confirm === '1' ? 'danger' : 'primary'" plain
                     icon="el-icon-caret-right" :loading="actionLoading === a.actionId"
                     @click="handleAction(a)">{{ a.actionName }}</el-button>
        </div>
        <!-- 最近一次动作执行返回：便于管理员直接验证 HTTP/INTERNAL/COMMAND 真实结果 -->
        <div v-if="lastActionResult" class="action-result-box">
          <div class="action-result-head">
            <span>最近一次动作返回：{{ lastActionTitle }}</span>
            <el-button type="text" size="mini" @click="lastActionResult = ''">收起</el-button>
          </div>
          <pre class="action-result-pre">{{ lastActionResult }}</pre>
        </div>
      </div>

      <!-- 托管模式：经实体处理器真实 CRUD（行键 = 字段 fieldKey） -->
      <template v-if="schema.page && schema.page.storeMode === 'MANAGED'">
        <el-row :gutter="10" class="mb8">
          <el-col :span="1.5">
            <el-button type="primary" plain icon="el-icon-plus" size="mini" @click="handleAdd">新增</el-button>
          </el-col>
          <el-col :span="1.5">
            <el-button type="danger" plain icon="el-icon-delete" size="mini" :disabled="managedMultiple"
                       @click="handleDelete">删除</el-button>
          </el-col>
        </el-row>

        <el-table v-loading="managedLoading" :data="managedRows" @selection-change="handleManagedSelectionChange">
          <el-table-column type="selection" width="55" align="center" />
          <el-table-column label="ID" align="center" prop="id" width="80" />
          <el-table-column v-for="col in columns" :key="'mcol-' + col.key" :label="col.label" align="center"
                           :min-width="col.type === 'TEXT' ? 200 : 120" show-overflow-tooltip>
            <template slot-scope="scope">
              <span>{{ formatCell(scope.row, col) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" align="center" width="140" class-name="small-padding fixed-width">
            <template slot-scope="scope">
              <el-button size="mini" type="text" icon="el-icon-edit" @click="handleUpdate(scope.row)">修改</el-button>
              <el-button size="mini" type="text" icon="el-icon-delete" @click="handleDelete(scope.row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>

        <pagination v-show="managedTotal > 0" :total="managedTotal" :page.sync="managedQuery.pageNum"
                    :limit.sync="managedQuery.pageSize" @pagination="loadManagedList" />
        <el-empty v-if="!managedLoading && !managedRows.length" description="该托管实体暂无数据，点击「新增」创建" />
      </template>

      <!-- 自由模式：动态列表 + 记录 CRUD -->
      <template v-if="schema.page && schema.page.storeMode === 'FREE'">
        <el-row :gutter="10" class="mb8">
          <el-col :span="1.5">
            <el-button type="primary" plain icon="el-icon-plus" size="mini" @click="handleAdd">新增</el-button>
          </el-col>
          <el-col :span="1.5">
            <el-button type="danger" plain icon="el-icon-delete" size="mini" :disabled="multiple"
                       @click="handleDelete">删除</el-button>
          </el-col>
        </el-row>

        <el-table v-loading="loading" :data="recordList" @selection-change="handleSelectionChange">
          <el-table-column type="selection" width="55" align="center" />
          <el-table-column label="记录ID" align="center" prop="recordId" width="80" />
          <el-table-column v-for="col in columns" :key="'col-' + col.key" :label="col.label" align="center"
                           :min-width="col.type === 'TEXT' ? 200 : 120" show-overflow-tooltip>
            <template slot-scope="scope">
              <span>{{ formatCell(scope.row, col) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="创建时间" align="center" prop="createTime" width="170" />
          <el-table-column label="操作" align="center" width="140" class-name="small-padding fixed-width">
            <template slot-scope="scope">
              <el-button size="mini" type="text" icon="el-icon-edit" @click="handleUpdate(scope.row)">修改</el-button>
              <el-button size="mini" type="text" icon="el-icon-delete" @click="handleDelete(scope.row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>

        <pagination v-show="total > 0" :total="total" :page.sync="queryParams.pageNum"
                    :limit.sync="queryParams.pageSize" @pagination="getList" />
      </template>

      <!-- 共用对话框：字段定义驱动动态表单（FREE 无字段定义时直接编辑 dataJson） -->
      <el-dialog :title="title" :visible.sync="open" width="600px" append-to-body>
        <el-alert v-if="!formFields.length && !hasLayout && isFree" type="info" show-icon :closable="false"
                  title="该页面尚未配置字段，将直接编辑 dataJson 原始 JSON。" style="margin-bottom: 12px" />
        <el-alert v-if="!formFields.length && !hasLayout && !isFree" type="warning" show-icon :closable="false"
                  title="托管页面必须配置字段定义才能写入数据。" style="margin-bottom: 12px" />
        <el-form ref="dataForm" :model="formData" :rules="activeRules" :label-width="formLabelWidth"
                 :label-position="formLabelPosition" :size="formSize" :disabled="formDisabled">
          <!-- confJson 单源渲染：按 formConf 全局配置 + 字段 span 栅格渲染 -->
          <template v-if="hasLayout">
            <el-row :gutter="formGutter">
              <el-col v-for="(f, idx) in confFields" :key="'conf-' + (f.vModel || idx)" :span="Number(f.span || formConf.span || 24)">
                <el-form-item :label="f.tag === 'el-button' ? '' : f.label"
                              :label-width="f.tag === 'el-button' ? '0' : undefined"
                              :prop="f.tag === 'el-button' ? undefined : f.vModel"
                              :rules="f.tag === 'el-button' ? [] : activeRules[f.vModel]">
                  <FormRender :conf="f" :value="f.tag === 'el-button' ? undefined : formData[f.vModel]"
                              @input="onFieldInput(f, $event)"
                              @change="onFieldChange(f, $event)" @click="onFieldClick(f)" />
                </el-form-item>
              </el-col>
            </el-row>
          </template>
          <!-- 旧字段兼容分支：无布局的遗留页面（后端首次拉取 schema 时一次性迁移为 layout，迁移完成前走此分支） -->
          <template v-else>
            <el-form-item v-for="f in formFields" :key="f.fieldKey" :label="f.fieldName"
                          :prop="f.fieldKey" :rules="fieldRule(f)">
              <el-input v-if="f.fieldType === 'STRING'" v-model="formData[f.fieldKey]"
                        :placeholder="f.defaultValue ? '默认：' + f.defaultValue : ''" />
              <el-input-number v-else-if="f.fieldType === 'NUMBER'" v-model="formData[f.fieldKey]"
                               :controls-position="'right'" style="width: 100%" />
              <el-switch v-else-if="f.fieldType === 'BOOLEAN'" v-model="formData[f.fieldKey]"
                         active-text="是" inactive-text="否" />
              <el-date-picker v-else-if="f.fieldType === 'DATE'" v-model="formData[f.fieldKey]"
                              type="datetime" value-format="yyyy-MM-dd HH:mm:ss"
                              placeholder="选择日期时间" style="width: 100%" />
              <el-input v-else-if="f.fieldType === 'TEXT'" v-model="formData[f.fieldKey]"
                        type="textarea" :rows="3" :placeholder="f.defaultValue ? '默认：' + f.defaultValue : ''" />
              <el-select v-else-if="f.fieldType === 'SELECT'" v-model="formData[f.fieldKey]"
                         :placeholder="f.defaultValue ? '默认：' + f.defaultValue : ''" style="width: 100%">
                <el-option v-for="o in optionList(f.options)" :key="o" :label="o" :value="o" />
              </el-select>
              <el-input v-else v-model="formData[f.fieldKey]" placeholder="请输入" />
            </el-form-item>
          </template>
          <el-form-item v-if="!formFields.length && !hasLayout && isFree" label="dataJson">
            <el-input v-model="rawJson" type="textarea" :rows="8"
                      placeholder="JSON 对象，如 {\"name\":\"张三\",\"age\":20}" />
          </el-form-item>
        </el-form>
        <div slot="footer" class="dialog-footer">
          <el-button type="primary" @click="submitForm">确 定</el-button>
          <el-button @click="cancel">取 消</el-button>
        </div>
      </el-dialog>

      <el-empty v-if="!loading && !schema.page" description="页面定义不存在或已被删除" />
    </div>
  </div>
</template>

<script>
import { schemaPage } from '@/api/custompanel'
import { listRecord, addRecord, editRecord, removeRecord, executeAction } from '@/api/custompanel'
import { managedList, managedAdd, managedUpdate, managedRemove } from '@/api/custompanel'
import { layoutLimits, storeModeOptions } from '@/api/custompanel'
import FormRender from '@/utils/generator/render'
import {
  parseLayout, renderableFields, buildRules, buildFormModel, normalizeValue, toSubmitData, toParams
} from '@/utils/generator/adapter'
import { fireEvent } from '@/utils/panelEvent'
// 返回页面管理用模块路由根，不在本文件写死段名
import soysContext from '@/soys/context'

export default {
  name: 'CustomPanelRender',
  components: { FormRender },
  data() {
    return {
      // 遮罩层
      loading: true,
      // 页面 ID（路由参数）
      pageId: undefined,
      // Schema：{ page, layout, fields, events, actions }
      schema: { page: null, layout: null, fields: [], events: [], actions: [] },
      // 后端 limits 下发的内联类型白名单（HTTP / INTERNAL）
      inlineTypes: [],
      // 后端 store-modes 下发的存储模式标签配置 [{value,label,desc,needEntity}]
      modeOptions: [],
      // confJson 单源渲染状态（有 layout 时走 render.js，否则旧字段分支）
      hasLayout: false,
      rawFields: [],
      confFields: [],
      confRules: {},
      formConf: {},
      // onLoad 只触发一次，避免列表/托管双通道重复触发
      loadEventFired: false,
      // 动态列（字段定义 → 表格列）
      columns: [],
      // 自由模式记录表格数据
      recordList: [],
      // 选中数组（自由）
      ids: [],
      // 非单个禁用（自由）
      multiple: true,
      // 总条数（自由）
      total: 0,
      // 查询参数（自由）
      queryParams: { pageNum: 1, pageSize: 10 },
      // 托管模式数据
      managedRows: [],
      managedIds: [],
      managedMultiple: true,
      managedTotal: 0,
      managedQuery: { pageNum: 1, pageSize: 10 },
      managedLoading: false,
      // 弹出层
      open: false,
      title: '',
      // 动态表单模型（键 = fieldKey，两模式共用）
      formData: {},
      // 无字段定义时直接编辑原始 JSON（仅 FREE）
      rawJson: '',
      // 当前编辑的记录 ID（FREE）
      currentRecordId: undefined,
      // 当前编辑的托管数据 ID（MANAGED）
      currentManagedId: undefined,
      // 正在执行的动作 ID（按钮级 loading）
      actionLoading: undefined,
      // 最近一次动作返回（序列化文本）与标题
      lastActionResult: '',
      lastActionTitle: ''
    }
  },
  computed: {
    // 表单字段（schema.fields 由后端从布局叶子数据控件派生，不含按钮）
    formFields() {
      return this.schema.fields || []
    },
    formRules() {
      return {}
    },
    // 生效校验规则：confJson 分支由 required/regList 生成，旧分支沿用字段定义
    activeRules() {
      return this.hasLayout ? this.confRules : this.formRules
    },
    // 表单标签宽度取 formConf.labelWidth
    formLabelWidth() {
      const w = this.formConf && this.formConf.labelWidth
      return w !== undefined && w !== null && w !== '' ? String(w) + 'px' : '120px'
    },
    formLabelPosition() {
      return (this.formConf && this.formConf.labelPosition) || 'right'
    },
    formSize() {
      return (this.formConf && this.formConf.size) || 'medium'
    },
    formDisabled() {
      return !!(this.formConf && this.formConf.disabled)
    },
    formGutter() {
      const g = this.formConf && this.formConf.gutter
      return g !== undefined && g !== null && g !== '' ? Number(g) : 0
    },
    // 事件条件 DSL 的字段白名单：schema.fields.fieldKey ∪ 布局数据控件 vModel ∪ 权威上下文键
    allowedFields() {
      const keys = []
      const push = k => {
        if (k && keys.indexOf(k) < 0) keys.push(k)
      }
      ;(this.schema.fields || []).forEach(f => push(f && f.fieldKey))
      ;(this.confFields || []).forEach(f => {
        if (f && f.vModel && f.tag !== 'el-button') push(f.vModel)
      })
      ;['pageId', 'recordId', 'operator'].forEach(push)
      return keys
    },
    // 是否自由模式（数据通道分派：/panel/record/* vs /panel/managed/{entity}/*，与后端服务判定一致）
    isFree() {
      return !this.schema.page || this.schema.page.storeMode === 'FREE'
    }
  },
  created() {
    this.pageId = Number(this.$route.params.pageId)
    this.loadLimits()
    this.loadModeOptions()
    this.loadSchema()
  },
  methods: {
    /** 拉取存储模式标签配置（后端枚举单源） */
    loadModeOptions() {
      storeModeOptions().then(response => {
        this.modeOptions = Array.isArray(response.data) ? response.data : []
      }).catch(() => {
        this.modeOptions = []
      })
    },
    modeLabel(value) {
      for (let i = 0; i < this.modeOptions.length; i++) {
        if (this.modeOptions[i].value === value) return this.modeOptions[i].label
      }
      return value || ''
    },
    modeTag(value) {
      const palette = ['success', 'warning', 'info', 'primary']
      for (let i = 0; i < this.modeOptions.length; i++) {
        if (this.modeOptions[i].value === value) return palette[i % palette.length]
      }
      return 'info'
    },
    /** 拉取后端 limits（内联类型白名单等运行时配置） */
    loadLimits() {
      layoutLimits().then(response => {
        const d = response.data || {}
        this.inlineTypes = Array.isArray(d.inlineTypes) ? d.inlineTypes : []
      }).catch(() => {
        this.inlineTypes = []
      })
    },
    /** 统一 fireEvent 参数（事件列表 + 白名单 + 后端内联白名单 + pageId） */
    eventOpts() {
      return {
        events: this.schema.events || [],
        allowedFields: this.allowedFields,
        inlineTypes: this.inlineTypes,
        pageId: this.pageId
      }
    },
    /** 加载页面 Schema（page + layout + fields + events + actions），按模式拉取数据 */
    loadSchema() {
      this.loading = true
      this.loadEventFired = false
      schemaPage(this.pageId).then(response => {
        this.schema = response.data || { page: null, layout: null, fields: [], events: [], actions: [] }
        this.prepareConf()
        this.buildColumns()
        if (this.schema.page && this.schema.page.storeMode === 'FREE') {
          this.getList()
        } else if (this.schema.page && this.schema.page.storeMode === 'MANAGED') {
          this.loadManagedList()
        } else {
          this.loading = false
          this.fireLoadEvent()
        }
      }).catch(() => {
        this.schema = { page: null, layout: null, fields: [], events: [], actions: [] }
        this.prepareConf()
        this.loading = false
      })
    },
    /** 解析 confJson 单源布局，准备 render.js 控件与校验规则 */
    prepareConf() {
      const parsed = parseLayout(this.schema.layout)
      this.hasLayout = !!parsed && (parsed.fields.length > 0 || !!(this.schema.layout))
      this.formConf = parsed ? parsed.formConf : {}
      this.rawFields = parsed ? parsed.fields : []
      this.confFields = renderableFields(this.rawFields)
      this.confRules = parsed ? buildRules(this.rawFields) : {}
    },
    /** 页面加载完成事件（onLoad）：列表数据就绪后触发一次 */
    fireLoadEvent() {
      if (this.loadEventFired || !this.schema.page) return
      this.loadEventFired = true
      fireEvent('onLoad', null, this.buildContext(), this.eventOpts())
    },
    /** 构建动态列表列：showInList='1' 字段（升序）；无展示字段时用全部字段 */
    buildColumns() {
      let shown = (this.schema.fields || []).filter(f => f.showInList === '1')
        .sort((a, b) => (a.sortOrder || 0) - (b.sortOrder || 0))
      if (!shown.length) {
        shown = (this.schema.fields || []).slice().sort((a, b) => (a.sortOrder || 0) - (b.sortOrder || 0))
      }
      this.columns = shown.map(f => ({ key: f.fieldKey, label: f.fieldName, type: f.fieldType }))
    },
    /** 查询记录列表（FREE） */
    getList() {
      this.loading = true
      listRecord(Object.assign({}, this.queryParams, { pageId: this.pageId })).then(response => {
        this.recordList = (response.rows || []).map(r => {
          let data = {}
          try { data = r.dataJson ? JSON.parse(r.dataJson) : {} } catch (e) { data = {} }
          return Object.assign({}, r, { _data: data })
        })
        this.total = response.total
        if (!this.columns.length) this.buildColumns()
        this.loading = false
        this.fireLoadEvent()
      })
    },
    /** 托管数据列表（MANAGED）：经实体处理器，行键 = 字段 fieldKey */
    loadManagedList() {
      this.managedLoading = true
      managedList(this.schema.page.entityName, Object.assign({}, this.managedQuery, { pageId: this.pageId }))
        .then(response => {
          this.managedRows = response.rows || []
          this.managedTotal = response.total
          this.managedLoading = false
          this.fireLoadEvent()
        }).catch(() => {
          this.managedRows = []
          this.managedTotal = 0
          this.managedLoading = false
        })
    },
    /** 单元格格式化：布尔转是/否（FREE 行 _data / MANAGED 行平铺键） */
    formatCell(row, col) {
      const src = row._data || row
      const val = src[col.key]
      if (col.type === 'BOOLEAN') {
        return (val === true || val === 'true' || val === '1') ? '是' : '否'
      }
      if (val === undefined || val === null || val === '') return '-'
      return String(val)
    },
    /** SELECT 选项拆分 */
    optionList(options) {
      if (!options) return []
      return String(options).split(',').map(o => o.trim()).filter(Boolean)
    },
    /** 字段级校验规则 */
    fieldRule(f) {
      if (f.required === '1') {
        return [{ required: true, message: f.fieldName + '不能为空', trigger: 'blur' }]
      }
      return []
    },
    /** 返回页面管理 */
    goBack() {
      if (this.$route.query.from) {
        this.$router.push(this.$route.query.from)
      } else {
        this.$router.push(soysContext.moduleRoot + '/page')
      }
    },
    // 多选框选中数据（FREE）
    handleSelectionChange(selection) {
      this.ids = selection.map(item => item.recordId)
      this.multiple = !selection.length
    },
    // 多选框选中数据（MANAGED）
    handleManagedSelectionChange(selection) {
      this.managedIds = selection.map(item => item.id)
      this.managedMultiple = !selection.length
    },
    /**
     * 事件上下文：{ pageId, recordId, operator, ...formData, _row }。
     * 传入真实数据行（含 recordId/id）时优先取该行记录 ID；工具栏按钮传入的 MouseEvent 不当作数据行。
     */
    buildContext(row) {
      const realRow = (row && typeof row === 'object' && (row.recordId != null || row.id != null)) ? row : null
      const rowId = realRow ? (realRow.recordId != null ? realRow.recordId : realRow.id) : undefined
      const ctx = {
        pageId: this.pageId,
        recordId: rowId != null ? rowId : (this.currentRecordId != null ? this.currentRecordId : this.currentManagedId),
        operator: (this.$store && this.$store.getters && this.$store.getters.name) || ''
      }
      Object.keys(this.formData || {}).forEach(k => {
        if (!(k in ctx)) ctx[k] = this.formData[k]
      })
      if (realRow) {
        const rowData = realRow._data || realRow
        Object.keys(rowData).forEach(k => {
          if (k.charAt(0) !== '_' && k !== 'pageId' && k !== 'recordId' && k !== 'operator') {
            ctx[k] = rowData[k]
          }
        })
      }
      ctx._row = realRow
      return ctx
    },
    /** conf 控件输入：同步 formData（按钮不入表单模型） */
    onFieldInput(field, value) {
      if (!field || !field.vModel || field.tag === 'el-button') return
      this.$set(this.formData, field.vModel, value)
    },
    /** conf 控件值变化 → onChange 事件（targetKey = vModel；先落最新值再构建条件上下文） */
    onFieldChange(field, value) {
      if (!field || !field.vModel || field.tag === 'el-button') return
      this.$set(this.formData, field.vModel, value)
      fireEvent('onChange', field.vModel, this.buildContext(), this.eventOpts())
    },
    /** conf 控件点击 → onClick 事件（targetKey = vModel；按钮控件以按钮 vModel 为绑定标识） */
    onFieldClick(field) {
      if (!field || !field.vModel) return
      fireEvent('onClick', field.vModel, this.buildContext(), this.eventOpts())
    },
    /**
     * 顶部动作栏按钮：直接执行该动作本身（不再额外 fireEvent('onClick', a.actionKey)，
     * 避免与页面级 onClick 事件叠加造成重复执行）。动作真实返回数据在下方卡片回显。
     */
    handleAction(a) {
      const run = () => {
        const ctx = this.buildContext()
        this.actionLoading = a.actionId
        executeAction(a.actionId, {
          params: toParams(ctx),
          pageId: ctx.pageId,
          recordId: ctx.recordId
        }).then(response => {
          this.actionLoading = undefined
          this.msgSuccess(response.msg || '动作已执行')
          this.lastActionTitle = (a.actionName || a.actionKey || '') + '（' + (a.actionType || '') + '）'
          if (response.data !== undefined && response.data !== null && response.data !== '') {
            try {
              const text = typeof response.data === 'string' ? response.data : JSON.stringify(response.data, null, 2)
              this.lastActionResult = text.length > 4000 ? text.slice(0, 4000) + '\n…（内容过长已截断）' : text
            } catch (e) {
              this.lastActionResult = String(response.data)
            }
          } else {
            this.lastActionResult = response.msg || '执行成功（无返回数据）'
          }
        }).catch(() => {
          // 失败消息由 request.js 统一弹出（后端 msg / HTTP 错误）
          this.actionLoading = undefined
        })
      }
      if (a.confirm === '1') {
        this.$confirm('确认执行动作「' + a.actionName + '」？', '动作确认', {
          confirmButtonText: '确定',
          cancelButtonText: '取消',
          type: 'warning'
        }).then(run).catch(() => {})
      } else {
        run()
      }
    },
    /** 新增按钮（按模式） */
    handleAdd() {
      this.resetFormData()
      this.open = true
      this.title = this.isFree ? '新增记录' : '新增数据'
      this.$nextTick(() => {
        if (this.$refs.dataForm) this.$refs.dataForm.clearValidate()
      })
    },
    /** 修改按钮（按模式） */
    handleUpdate(row) {
      fireEvent('onClick', 'edit', this.buildContext(row), this.eventOpts())
      this.resetFormData()
      if (!this.isFree) {
        this.currentManagedId = row.id
        this.fillForm(row)
        this.open = true
        this.title = '修改数据'
      } else {
        this.currentRecordId = row.recordId
        this.fillForm(row._data || {})
        this.open = true
        this.title = '修改记录'
      }
      this.$nextTick(() => {
        if (this.$refs.dataForm) this.$refs.dataForm.clearValidate()
      })
    },
    /** 行数据 → 表单模型回填（遍历拍平后的 confFields，按控件类型转换；按钮不回填） */
    fillForm(obj) {
      const src = obj || {}
      if (this.hasLayout) {
        this.confFields.forEach(f => {
          if (f && f.vModel && f.tag !== 'el-button') {
            this.$set(this.formData, f.vModel, normalizeValue(f, src[f.vModel]))
          }
        })
        return
      }
      const fields = this.formFields
      if (fields.length) {
        for (const f of fields) {
          const v = src[f.fieldKey]
          if (f.fieldType === 'NUMBER') {
            this.$set(this.formData, f.fieldKey, (v === undefined || v === null || v === '') ? undefined : Number(v))
          } else if (f.fieldType === 'BOOLEAN') {
            this.$set(this.formData, f.fieldKey, (v === true || v === 'true' || v === '1'))
          } else {
            this.$set(this.formData, f.fieldKey, (v === undefined || v === null) ? '' : String(v))
          }
        }
      } else if (this.isFree) {
        this.rawJson = JSON.stringify(src, null, 2)
      }
    },
    /** 表单数据重置 */
    resetFormData() {
      this.currentRecordId = undefined
      this.currentManagedId = undefined
      this.rawJson = ''
      if (this.hasLayout) {
        this.formData = buildFormModel(this.rawFields)
        return
      }
      const data = {}
      for (const f of this.formFields) {
        if (f.fieldType === 'NUMBER') {
          data[f.fieldKey] = undefined
        } else if (f.fieldType === 'BOOLEAN') {
          data[f.fieldKey] = false
        } else if (f.defaultValue !== undefined && f.defaultValue !== null && f.defaultValue !== '') {
          data[f.fieldKey] = f.fieldType === 'DATE' ? f.defaultValue : String(f.defaultValue)
        } else {
          data[f.fieldKey] = ''
        }
      }
      this.formData = data
    },
    // 取消按钮
    cancel() {
      this.open = false
    },
    /** 提交：校验通过 → beforeSubmit 事件（失败关闭） → 保存 → afterSubmit 事件 */
    submitForm() {
      if (this.formFields.length || this.hasLayout) {
        this.$refs.dataForm.validate(valid => {
          if (valid) this.runBeforeSubmit(() => this.doSubmit())
        })
        return
      }
      if (this.isFree) {
        // 无字段定义：校验原始 JSON
        try {
          const obj = JSON.parse(this.rawJson)
          if (typeof obj !== 'object' || obj === null || Array.isArray(obj)) {
            this.$message.error('dataJson 必须是 JSON 对象')
            return
          }
          this.runBeforeSubmit(() => this.doSubmit(obj))
        } catch (e) {
          this.$message.error('dataJson 不是合法 JSON：' + e.message)
        }
      }
    },
    /** beforeSubmit：失败关闭——显式 blocked=true、接口错误/异常均阻断提交并展示原因 */
    runBeforeSubmit(next) {
      fireEvent('beforeSubmit', null, this.buildContext(), this.eventOpts()).then(result => {
        if (result.blocked) {
          const detail = (result.reasons && result.reasons.length) ? result.reasons.join('；') : '事件显式要求阻断'
          this.$message.warning('已阻止提交：' + detail)
          return
        }
        next()
      }).catch(() => {
        this.$message.error('提交前检查失败，已阻止提交')
      })
    },
    /** 实际保存：confJson 分支按控件类型归一，旧分支沿用字段定义 */
    doSubmit(rawObj) {
      if (this.hasLayout) {
        const data = toSubmitData(this.rawFields, this.formData)
        if (this.isFree) this.saveRecord(JSON.stringify(data))
        else this.saveManaged(data)
        return
      }
      if (rawObj) {
        this.saveRecord(JSON.stringify(rawObj))
        return
      }
      if (this.isFree) this.saveRecord(JSON.stringify(this.formData))
      else this.saveManaged(this.formData)
    },
    /** afterSubmit：保存成功后触发（非阻断），返回 Promise 供清理临时记录态 */
    fireAfterSubmit() {
      return fireEvent('afterSubmit', null, this.buildContext(), this.eventOpts())
    },
    /** afterSubmit 完成后清理临时 currentId（仅当期间未被新一次编辑覆盖），避免污染后续顶部动作按钮上下文 */
    clearCurrentIds(recordId, managedId) {
      if (recordId !== undefined && this.currentRecordId === recordId) this.currentRecordId = undefined
      if (managedId !== undefined && this.currentManagedId === managedId) this.currentManagedId = undefined
    },
    /** 保存记录（FREE 新增 / 修改） */
    saveRecord(dataJson) {
      const payload = { pageId: this.pageId, dataJson }
      if (this.currentRecordId !== undefined) {
        const rid = this.currentRecordId
        editRecord(rid, payload).then(() => {
          this.msgSuccess('修改成功')
          this.open = false
          this.fireAfterSubmit().then(() => this.clearCurrentIds(rid, undefined))
          this.getList()
        })
      } else {
        addRecord(payload).then(response => {
          if (response && response.data && response.data.recordId != null) {
            this.currentRecordId = response.data.recordId
          }
          const newRid = this.currentRecordId
          this.msgSuccess('新增成功')
          this.open = false
          this.fireAfterSubmit().then(() => this.clearCurrentIds(newRid, undefined))
          this.getList()
        })
      }
    },
    /** 保存托管数据（MANAGED 新增 / 修改）：表单值转字符串（含空串以便清空），键 = fieldKey */
    saveManaged(obj) {
      const data = {}
      for (const k in obj) {
        if (obj[k] !== undefined && obj[k] !== null) {
          data[k] = typeof obj[k] === 'object' ? JSON.stringify(obj[k]) : String(obj[k])
        }
      }
      const payload = { pageId: this.pageId, data }
      if (this.currentManagedId !== undefined) {
        const mid = this.currentManagedId
        managedUpdate(this.schema.page.entityName, mid, payload).then(() => {
          this.msgSuccess('修改成功')
          this.open = false
          this.fireAfterSubmit().then(() => this.clearCurrentIds(undefined, mid))
          this.loadManagedList()
        })
      } else {
        managedAdd(this.schema.page.entityName, payload).then(response => {
          if (response && response.data) {
            const rid = response.data.id != null ? response.data.id : response.data.recordId
            if (rid != null) this.currentManagedId = rid
          }
          const newMid = this.currentManagedId
          this.msgSuccess('新增成功')
          this.open = false
          this.fireAfterSubmit().then(() => this.clearCurrentIds(undefined, newMid))
          this.loadManagedList()
        })
      }
    },
    /** 删除按钮（按模式）：先校验勾选并在用户确认后才触发 onClick(delete) 与删除接口 */
    handleDelete(row) {
      const isRow = row && typeof row === 'object' && (row.recordId != null || row.id != null)
      const realRow = isRow ? row : null
      if (!this.isFree) {
        const ids = realRow ? realRow.id : this.managedIds
        if (!ids || (Array.isArray(ids) && !ids.length)) {
          this.$message.warning('请先勾选要删除的托管数据')
          return
        }
        const ctx = this.buildContext(realRow)
        if (!realRow) ctx.recordId = Array.isArray(ids) ? ids.join(',') : ids
        this.$confirm('确认删除选中的托管数据？', '删除确认', {
          confirmButtonText: '确定',
          cancelButtonText: '取消',
          type: 'warning'
        }).then(() => {
          fireEvent('onClick', 'delete', ctx, this.eventOpts())
          return managedRemove(this.schema.page.entityName, ids, { pageId: this.pageId })
        }).then(() => {
          this.loadManagedList()
          this.msgSuccess('删除成功')
        }).catch(() => {})
        return
      }
      const recordIds = realRow ? realRow.recordId : this.ids
      if (!recordIds || (Array.isArray(recordIds) && !recordIds.length)) {
        this.$message.warning('请先勾选要删除的记录')
        return
      }
      const ctx = this.buildContext(realRow)
      if (!realRow) ctx.recordId = Array.isArray(recordIds) ? recordIds.join(',') : recordIds
      this.$confirm('确认删除选中的记录数据？', '删除确认', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }).then(() => {
        fireEvent('onClick', 'delete', ctx, this.eventOpts())
        return removeRecord(recordIds)
      }).then(() => {
        this.getList()
        this.msgSuccess('删除成功')
      }).catch(() => {})
    }
  }
}
</script>

<style scoped>
.render-header {
  margin-bottom: 16px;
}
.render-title {
  display: inline-block;
  margin: 0 0 0 12px;
  vertical-align: middle;
  font-size: 20px;
}
.render-meta {
  margin-top: 6px;
  color: var(--mc-text-dim, #909399);
  font-size: 13px;
}
.render-actions {
  margin-top: 12px;
}
.action-result-box {
  margin-top: 12px;
  border: 1px solid var(--mc-line, #ebeef5);
  border-radius: 4px;
  padding: 8px 12px;
  background: var(--mc-panel-2, #fafafa);
}
.action-result-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 12px;
  color: var(--mc-text-dim, #909399);
}
.action-result-pre {
  margin: 6px 0 0 0;
  max-height: 180px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-all;
  font-size: 12px;
  color: var(--mc-text, #303133);
}
</style>
