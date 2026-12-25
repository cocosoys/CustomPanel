<template>
  <div class="app-container">
    <!-- 查询表单 -->
    <el-form :model="queryParams" ref="queryForm" :inline="true" v-show="showSearch">
      <el-form-item label="所属页面" prop="pageId">
        <el-select v-model="queryParams.pageId" placeholder="全部页面" clearable filterable size="small"
                   style="width: 220px" @change="handleQuery">
          <el-option v-for="p in pageOptions" :key="p.pageId" :label="p.pageName + '（' + p.pageKey + '）'"
                     :value="p.pageId" />
        </el-select>
      </el-form-item>
      <el-form-item label="动作键" prop="actionKey">
        <el-input v-model="queryParams.actionKey" placeholder="请输入动作键" clearable size="small"
                  style="width: 180px" @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item label="动作名称" prop="actionName">
        <el-input v-model="queryParams.actionName" placeholder="请输入动作名称" clearable size="small"
                  style="width: 180px" @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" size="mini" @click="handleQuery">搜索</el-button>
        <el-button icon="el-icon-refresh" size="mini" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <el-row :gutter="10" class="mb8">
      <el-col :span="1.5">
        <el-button type="primary" plain icon="el-icon-plus" size="mini" @click="handleAdd">新增</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button type="danger" plain icon="el-icon-delete" size="mini" :disabled="multiple"
                   @click="handleDelete">删除</el-button>
      </el-col>
      <right-toolbar :showSearch.sync="showSearch" @queryTable="getList"></right-toolbar>
    </el-row>

    <el-table v-loading="loading" :data="actionList" @selection-change="handleSelectionChange">
      <el-table-column type="selection" width="55" align="center" />
      <el-table-column label="动作ID" align="center" prop="actionId" width="80" />
      <el-table-column label="所属页面" align="center" width="170" show-overflow-tooltip>
        <template slot-scope="scope">
          {{ pageNameMap[scope.row.pageId] || ('页面 #' + scope.row.pageId) }}
        </template>
      </el-table-column>
      <el-table-column label="动作键" align="center" prop="actionKey" width="120" />
      <el-table-column label="动作名称" align="center" prop="actionName" width="150" />
      <el-table-column label="类型" align="center" prop="actionType" width="120">
        <template slot-scope="scope">
          <el-tag :type="typeTag(scope.row.actionType)">{{ typeLabel(scope.row.actionType) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="动作目标" align="center" prop="actionTarget" show-overflow-tooltip />
      <el-table-column label="二次确认" align="center" prop="confirm" width="90">
        <template slot-scope="scope">
          <el-tag v-if="scope.row.confirm === '1'" type="warning">是</el-tag>
          <el-tag v-else type="info">否</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="权限" align="center" prop="permission" width="180" show-overflow-tooltip>
        <template slot-scope="scope">
          <span>{{ scope.row.permission || '不额外限制' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="排序" align="center" prop="sortOrder" width="70" />
      <el-table-column label="操作" align="center" width="140" class-name="small-padding fixed-width">
        <template slot-scope="scope">
          <el-button size="mini" type="text" icon="el-icon-edit" @click="handleUpdate(scope.row)">修改</el-button>
          <el-button size="mini" type="text" icon="el-icon-delete" @click="handleDelete(scope.row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-show="total > 0" :total="total" :page.sync="queryParams.pageNum"
                :limit.sync="queryParams.pageSize" @pagination="getList" />

    <!-- 新增 / 修改对话框 -->
    <el-dialog :title="title" :visible.sync="open" width="620px" append-to-body>
      <el-form ref="form" :model="form" :rules="rules" label-width="110px">
        <el-form-item label="所属页面" prop="pageId">
          <el-select v-model="form.pageId" placeholder="请选择所属页面" filterable style="width: 100%">
            <el-option v-for="p in pageOptions" :key="p.pageId" :label="p.pageName + '（' + p.pageKey + '）'"
                       :value="p.pageId" />
          </el-select>
        </el-form-item>
        <el-form-item label="动作键" prop="actionKey">
          <el-input v-model="form.actionKey" placeholder="英文标识，如 reset" />
        </el-form-item>
        <el-form-item label="动作名称" prop="actionName">
          <el-input v-model="form.actionName" placeholder="按钮文案，如 重置库存" />
        </el-form-item>
        <el-form-item label="动作类型" prop="actionType">
          <el-select v-model="form.actionType" style="width: 100%">
            <el-option v-for="t in typeOptions" :key="t.value" :label="t.label + ' ' + t.value" :value="t.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="动作目标" prop="actionTarget">
          <el-input v-model="form.actionTarget" :placeholder="targetPlaceholder" />
          <div class="form-tip">{{ targetTip }}</div>
        </el-form-item>
        <el-form-item label="二次确认" prop="confirm">
          <el-radio-group v-model="form.confirm">
            <el-radio label="1">是</el-radio>
            <el-radio label="0">否</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="权限标识" prop="permission">
          <el-input v-model="form.permission" placeholder="权限节点（留空 = 不额外限制；持有执行接口权限者均可触发）" />
          <div class="form-tip">权限节点中的英文冒号与点号等价（如 custompanel:xxx 与 custompanel.xxx 均识别）；后台控制台命令请设置严格权限节点。</div>
        </el-form-item>
        <el-form-item label="排序号" prop="sortOrder">
          <el-input-number v-model="form.sortOrder" :min="0" controls-position="right" style="width: 180px" />
        </el-form-item>
        <el-form-item label="备注" prop="remark">
          <el-input v-model="form.remark" type="textarea" placeholder="请输入备注" />
        </el-form-item>
      </el-form>
      <div slot="footer" class="dialog-footer">
        <el-button type="primary" @click="submitForm">确 定</el-button>
        <el-button @click="cancel">取 消</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import { listPage, listAction, getAction, addAction, editAction, removeAction } from '@/api/custompanel'
import { actionTypeOptions as fetchActionTypeOptions } from '@/api/custompanel'

/** 各类型动作目标的填写提示（仅文案提示，动作类型取值以接口下发为准） */
const TARGET_HINTS = {
  COMMAND: {
    placeholder: '后台控制台命令（可带或不带前导 /），如 give {player} minecraft:diamond 1',
    tip: '在主线程同步执行并返回真实结果（超时 10 秒；未知命令或取消返回失败）；支持 {fieldKey} 原样插值，{player}/{operator}/{pageId} 由服务端按当前凭证覆盖。'
  },
  HTTP: {
    placeholder: 'http:// 或 https:// 地址，可加方法头（默认 GET），如 POST https://example.com/hook?name={name}',
    tip: 'URL 中 {fieldKey} 替换值自动做 UTF-8 URL 编码；非 GET/HEAD 方法会把上下文参数作为 JSON 请求体发送；拦截内网/环回地址，绝不携带玩家凭证。'
  },
  INTERNAL: {
    placeholder: '逻辑路径，如 /panel/page/list 或 POST /panel/record；也支持 /api/plugins/<插件>/... 全路径',
    tip: '调用本机已注册接口：裸 /panel/... 自动补 /api/plugins/CustomPanel 前缀；URL 参数插值自动编码；透传调用者凭证，内层端点自身权限仍生效。'
  }
}

export default {
  name: 'CustomPanelAction',
  data() {
    return {
      // 遮罩层
      loading: true,
      // 选中数组
      ids: [],
      // 非单个禁用
      multiple: true,
      // 显示搜索条件
      showSearch: true,
      // 总条数
      total: 0,
      // 动作表格数据
      actionList: [],
      // 页面下拉数据
      pageOptions: [],
      // 动作类型选项（后端 /panel/action/types 下发 [{value,label}]）
      typeOptions: [],
      // 弹出层标题
      title: '',
      // 是否显示弹出层
      open: false,
      // 查询参数
      queryParams: {
        pageNum: 1,
        pageSize: 10,
        pageId: undefined,
        actionKey: undefined,
        actionName: undefined
      },
      // 表单参数
      form: {
        actionId: undefined,
        pageId: undefined,
        actionKey: undefined,
        actionName: undefined,
        actionType: '',
        actionTarget: undefined,
        confirm: '0',
        permission: undefined,
        sortOrder: 0,
        remark: undefined
      },
      // 表单校验
      rules: {
        pageId: [{ required: true, message: '所属页面不能为空', trigger: 'change' }],
        actionKey: [{ required: true, message: '动作键不能为空', trigger: 'blur' }],
        actionName: [{ required: true, message: '动作名称不能为空', trigger: 'blur' }],
        actionType: [{ required: true, message: '动作类型不能为空', trigger: 'change' }],
        actionTarget: [{ required: true, message: '动作目标不能为空', trigger: 'blur' }]
      }
    }
  },
  computed: {
    /** 页面ID → 页面名（key）映射，用于列表展示 */
    pageNameMap() {
      const m = {}
      for (const p of this.pageOptions) {
        m[p.pageId] = p.pageName + '（' + p.pageKey + '）'
      }
      return m
    },
    targetPlaceholder() {
      const hint = TARGET_HINTS[this.form.actionType]
      return (hint && hint.placeholder) || '命令串 / HTTP(S) 地址 / 内部接口逻辑路径'
    },
    targetTip() {
      const hint = TARGET_HINTS[this.form.actionType]
      return (hint && hint.tip) || '支持 {fieldKey} 字段占位插值；具体执行规则取决于所选动作类型。'
    }
  },
  created() {
    // 支持 /custompanel-erp/action?pageId= 路由预选（页面管理"动作"入口跳转）
    const pre = this.$route.query.pageId
    if (pre) {
      this.queryParams.pageId = Number(pre)
    }
    this.loadTypes()
    this.loadPageOptions()
    this.getList()
  },
  methods: {
    /** 动作类型标签文案（来自后端枚举单源，未知值原样展示） */
    typeLabel(type) {
      for (let i = 0; i < this.typeOptions.length; i++) {
        if (this.typeOptions[i].value === type) return this.typeOptions[i].label
      }
      return type
    },
    /** 动作类型标签配色：按后端下发选项顺序循环色板 */
    typeTag(type) {
      const palette = ['success', 'warning', 'info', 'primary']
      for (let i = 0; i < this.typeOptions.length; i++) {
        if (this.typeOptions[i].value === type) return palette[i % palette.length]
      }
      return ''
    },
    /** 默认动作类型取后端下发首项 */
    defaultActionType() {
      return this.typeOptions.length ? this.typeOptions[0].value : ''
    },
    /** 加载动作类型下拉（后端单源） */
    loadTypes() {
      fetchActionTypeOptions().then(response => {
        this.typeOptions = Array.isArray(response.data) ? response.data : []
        if (!this.form.actionType) this.form.actionType = this.defaultActionType()
      }).catch(() => {
        this.typeOptions = []
      })
    },
    /** 加载页面下拉（全量） */
    loadPageOptions() {
      listPage({ pageNum: 1, pageSize: 1000 }).then(response => {
        this.pageOptions = response.rows
      })
    },
    /** 查询动作列表 */
    getList() {
      this.loading = true
      listAction(this.queryParams).then(response => {
        this.actionList = response.rows
        this.total = response.total
        this.loading = false
      }).catch(() => {
        this.loading = false
      })
    },
    // 取消按钮
    cancel() {
      this.open = false
      this.reset()
    },
    // 表单重置
    reset() {
      this.form = {
        actionId: undefined,
        pageId: this.queryParams.pageId,
        actionKey: undefined,
        actionName: undefined,
        actionType: this.defaultActionType(),
        actionTarget: undefined,
        confirm: '0',
        permission: undefined,
        sortOrder: 0,
        remark: undefined
      }
      this.resetForm('form')
    },
    /** 搜索按钮操作 */
    handleQuery() {
      this.queryParams.pageNum = 1
      this.getList()
    },
    /** 重置按钮操作 */
    resetQuery() {
      this.resetForm('queryForm')
      this.handleQuery()
    },
    // 多选框选中数据
    handleSelectionChange(selection) {
      this.ids = selection.map(item => item.actionId)
      this.multiple = !selection.length
    },
    /** 新增按钮操作 */
    handleAdd() {
      this.reset()
      if (!this.form.actionType) {
        this.form.actionType = this.defaultActionType()
      }
      this.open = true
      this.title = '新增动作'
    },
    /** 修改按钮操作 */
    handleUpdate(row) {
      this.reset()
      getAction(row.actionId).then(response => {
        this.form = response.data
        this.open = true
        this.title = '修改动作'
      })
    },
    /** 提交按钮 */
    submitForm() {
      this.$refs.form.validate(valid => {
        if (valid) {
          if (this.form.actionId !== undefined && this.form.actionId !== null) {
            editAction(this.form.actionId, this.form).then(() => {
              this.msgSuccess('修改成功')
              this.open = false
              this.getList()
            })
          } else {
            addAction(this.form).then(() => {
              this.msgSuccess('新增成功')
              this.open = false
              this.getList()
            })
          }
        }
      })
    },
    /** 删除按钮操作 */
    handleDelete(row) {
      const actionIds = (row && row.actionId != null) ? row.actionId : this.ids
      this.$confirm('确认删除选中的动作数据？被事件引用的动作将被后端拒绝删除。', '删除确认', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }).then(() => {
        return removeAction(actionIds)
      }).then(() => {
        this.getList()
        this.msgSuccess('删除成功')
      }).catch(() => {})
    }
  }
}
</script>

<style scoped>
.form-tip {
  font-size: 12px;
  color: var(--mc-text-dim, #909399);
  line-height: 1.5;
  margin-top: 4px;
}
</style>
